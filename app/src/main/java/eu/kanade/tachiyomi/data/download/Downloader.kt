package eu.kanade.tachiyomi.data.download

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.manga.model.getComicInfo
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.library.LibraryUpdateNotifier
import eu.kanade.tachiyomi.data.notification.NotificationHandler
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import nl.adaptivity.xmlutil.serialization.XML
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.core.metadata.comicinfo.COMIC_INFO_FILE
import tachiyomi.core.metadata.comicinfo.ComicInfo
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException

/**
 * This class is the one in charge of downloading chapters.
 *
 * Its queue contains the list of chapters to download.
 */
class Downloader(
    private val context: Context,
    private val provider: DownloadProvider,
    private val cache: DownloadCache,
    private val sourceManager: SourceManager = Injekt.get(),
    private val chapterCache: ChapterCache = Injekt.get(),
    private val downloadPreferences: DownloadPreferences = Injekt.get(),
    private val xml: XML = Injekt.get(),
    private val getCategories: GetCategories = Injekt.get(),
    private val getTracks: GetTracks = Injekt.get(),
) {

    /**
     * Store for persisting downloads across restarts.
     */
    private val store = DownloadStore(context)

    /**
     * Queue where active downloads are kept.
     */
    private val _queueState = MutableStateFlow<List<Download>>(emptyList())
    val queueState = _queueState.asStateFlow()

    /**
     * Notifier for the downloader state and progress.
     */
    private val notifier by lazy { DownloadNotifier(context) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // A cancelled writer may still be closing its stream when the user presses Resume.
    private val chapterLocks = Array(64) { Mutex() }

    @Volatile
    private var downloaderJob: Job? = null

    /**
     * Whether the downloader is running.
     */
    val isRunning: Boolean
        get() = downloaderJob?.isActive ?: false

    /**
     * Whether the downloader is paused
     */
    @Volatile
    var isPaused: Boolean = false

    internal enum class RestoreState { LOADING, READY, FAILED }

    private val restoreStatus = MutableStateFlow(RestoreState.LOADING)
    internal val restoreState = restoreStatus.asStateFlow()

    @Volatile
    private var restoration = loadQueue()

    private fun loadQueue() = scope.launch {
        try {
            sourceManager.isInitialized.first { it }
            val saved = store.restore()
            saved.forEach { it.status = if (it.failure == null) Download.State.QUEUE else Download.State.ERROR }
            synchronized(this@Downloader) {
                if (!isActive) return@launch
                _queueState.update { current ->
                    val existing = current.mapTo(hashSetOf()) { it.chapter.id }
                    saved.filterNot { it.chapter.id in existing } + current
                }
                restoreStatus.value = RestoreState.READY
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logcat(LogPriority.ERROR, error)
            restoreStatus.value = RestoreState.FAILED
        }
    }

    @Synchronized
    internal fun retryRestore() {
        if (restoreStatus.compareAndSet(RestoreState.FAILED, RestoreState.LOADING)) {
            restoration = loadQueue()
        }
    }

    @Volatile private var repairSelection: Set<Long>? = null

    internal suspend fun startAfterRestore(retryErrors: Boolean = true, repairsOnly: Boolean = false): Boolean {
        restoration.join()
        return restoreStatus.value == RestoreState.READY && start(retryErrors, repairsOnly)
    }

    /**
     * Starts the downloader. It doesn't do anything if it's already running or there isn't anything
     * to download.
     *
     * @return true if the downloader is started, false otherwise.
     */
    @Synchronized
    fun start(retryErrors: Boolean = true, repairsOnly: Boolean = false): Boolean {
        if (isRunning || queueState.value.isEmpty()) {
            return false
        }

        val snapshot = queueState.value
        if (!repairsOnly && retryErrors && snapshot.all { it.held.value }) {
            snapshot.forEach { it.held.value = false }
            store.updateCheckpoint(snapshot)
        }
        val pending = if (repairsOnly) repairCandidates(snapshot) else snapshot.filter {
            !it.held.value && it.status != Download.State.DOWNLOADED && (retryErrors || it.status != Download.State.ERROR)
        }
        if (pending.isEmpty()) return false
        repairSelection = if (repairsOnly) pending.mapTo(hashSetOf()) { it.chapter.id } else null
        notifier.dismissError()
        val failed = pending.filter { it.status == Download.State.ERROR }
        if (retryErrors) failed.forEach(::resetFailed)
        if (failed.isNotEmpty()) store.updateCheckpoint(failed)
        pending.forEach { if (it.status != Download.State.QUEUE) it.status = Download.State.QUEUE }

        isPaused = false

        launchDownloaderJob()

        return true
    }

    /**
     * Stops the downloader.
     */
    @Synchronized
    fun stop(reason: String? = null) {
        cancelDownloaderJob()
        queueState.value
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { markFailed(it, FailureCode.INTERRUPTED) }

        if (reason != null) {
            notifier.onWarning(reason)
            return
        }

        if (isPaused && queueState.value.isNotEmpty()) {
            notifier.onPaused()
        } else {
            notifier.onComplete()
        }

        isPaused = false

        DownloadJob.stop(context)
    }

    /**
     * Pauses the downloader
     */
    @Synchronized
    fun pause() {
        cancelDownloaderJob()
        queueState.value
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { it.status = Download.State.QUEUE }
        isPaused = true
    }

    /**
     * Removes everything from the queue.
     */
    @Synchronized
    fun clearQueue() {
        restoration.cancel()
        restoreStatus.value = RestoreState.READY
        cancelDownloaderJob()

        internalClearQueue()
        notifier.dismissError()
        notifier.dismissProgress()
    }

    private val cooldowns by lazy { context.getSharedPreferences("orpheus_source_deadlines", Context.MODE_PRIVATE) }
    private val budget = RequestBudget(
        readDeadline = { cooldowns.getLong(it.toString(), 0L) },
        rememberDeadline = { id, date -> cooldowns.edit().putLong(id.toString(), date).apply() },
    )
    private val directoryLock = Mutex()
    private val revision = MutableStateFlow(0L)
    private fun wake() { revision.update { it + 1 } }

    private val recent = MutableStateFlow<List<FinishedChapter>>(emptyList())
    internal val completed = recent.asStateFlow()
    internal fun clearCompleted() { recent.value = emptyList() }

    @Synchronized
    internal fun hold(item: Download, pause: Boolean): Boolean {
        if (queueState.value.none { it === item }) return false
        item.held.value = pause
        if (!pause) repairSelection = repairSelection?.plus(item.chapter.id)
        if (!pause && item.status == Download.State.ERROR) resetFailed(item)
        store.updateCheckpoint(listOf(item))
        wake()
        return true
    }

    @Synchronized
    internal fun useLegacy(item: Download, name: String): Boolean {
        if (item.status != Download.State.ERROR || name != item.legacyCandidate || item.stageBase != null ||
            queueState.value.any { it !== item && it.manga.id == item.manga.id && it.stageBase == name }
        ) return false
        Staging.bind(item, name)
        return hold(item, false)
    }

    @Synchronized
    internal fun prioritize(item: Download) {
        val queue = queueState.value
        if (queue.none { it === item }) return
        val ordered = listOf(item) + queue.filterNot { it === item }
        store.addAll(ordered)
        _queueState.value = ordered
        wake()
    }

    @Synchronized
    internal fun retryMissingImages(): Int {
        val targets = repairCandidates(queueState.value)
        if (targets.isEmpty()) return 0
        if (!isRunning) {
            // Keep all checkpoints in Failed until the worker has checked network consent.
            DownloadJob.start(context, repairsOnly = true)
            return targets.size
        }
        repairSelection = repairSelection?.plus(targets.map { it.chapter.id })
        targets.forEach(::resetFailed)
        store.updateCheckpoint(targets)
        wake()
        return targets.size
    }

    /** Observe only the reader's committed cache entries. An idle queue still needs explicit Resume. */
    @Synchronized
    internal fun readerPageCached(
        sourceId: Long,
        mangaId: Long,
        chapterId: Long,
        chapterUrl: String,
        count: Int,
        index: Int,
        imageUrl: String,
    ) {
        val item = queueState.value.firstOrNull { it.chapter.id == chapterId } ?: return
        if (!item.acceptReaderImage(sourceId, mangaId, chapterId, chapterUrl, count, index, imageUrl)) return
        if (!isRunning || isPaused || !item.canRepairImages() || repairSelection?.contains(chapterId) == false) return
        if (item.pendingNumbers().any { it !in item.readerImages.keys }) return
        resetFailed(item)
        store.updateCheckpoint(listOf(item))
        wake()
    }

    private fun resetFailed(item: Download) {
        item.retryMissingImages = item.imageNotFound
        item.failure = null
        item.failedPage = null
        item.httpStatus = null
        item.throttleCount = 0
        item.status = Download.State.QUEUE
    }

    /** One event loop owns job selection. Keep other sources running during cooldowns. */
    private fun launchDownloaderJob() {
        if (isRunning) return
        val run = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val running = mutableMapOf<Long, Pair<Download, Job>>()
            val owner = currentCoroutineContext()[Job]
            supervisorScope {
                while (isActive) {
                    val version = revision.value
                    val queue = queueState.value
                    val now = System.currentTimeMillis()
                    for ((id, entry) in running.toMap()) {
                        val (item, job) = entry
                        if (item.held.value || queue.none { it === item }) job.cancel()
                        if (job.isCompleted) {
                            running.remove(id)
                            if (item.status == Download.State.DOWNLOADING) item.status = Download.State.QUEUE
                        }
                    }
                    var delayMs = Long.MAX_VALUE
                    val selected = repairSelection
                    val available = queue.filter { item ->
                        if (selected != null && item.chapter.id !in selected) return@filter false
                        if (item.held.value || item.status != Download.State.QUEUE || item.chapter.id in running) {
                            return@filter false
                        }
                        val until = budget.until(item.manga.source)
                        item.deferredUntil.value = if (until > now) until else 0L
                        if (until > now) delayMs = minOf(delayMs, until - now)
                        until <= now
                    }
                    if (running.isEmpty() && available.isEmpty() && delayMs != Long.MAX_VALUE) {
                        notifier.onCooldown(delayMs)
                    }
                    val limits = downloadPreferences.limits()
                    fun Download.slot() = Slot(chapter.id, manga.source)
                    val next = nextChapters(
                        running.values.map { it.first.slot() },
                        available.map { it.slot() },
                        limits,
                    )
                    for (id in next) {
                        val item = available.first { it.chapter.id == id }
                        val job = launchDownloadJob(item)
                        running[id] = item to job
                        job.invokeOnCompletion { wake() }
                    }
                    if (running.isEmpty() && available.isEmpty() && delayMs == Long.MAX_VALUE) {
                        val ended = synchronized(this@Downloader) {
                            if (owner !== downloaderJob || version != revision.value) false else {
                                isPaused = queue.any { it.held.value || it.status == Download.State.QUEUE }
                                stop()
                                true
                            }
                        }
                        if (ended) break
                        continue
                    }
                    // The timeout also notices profile changes without restarting active transfers.
                    kotlinx.coroutines.withTimeoutOrNull(minOf(delayMs, 3000L)) {
                        revision.first { it != version }
                    }
                }
            }
        }
        downloaderJob = run
        run.start()
    }

    private fun CoroutineScope.launchDownloadJob(download: Download) = launch {
        val lock = chapterLocks[(download.chapter.id.hashCode() and Int.MAX_VALUE) % chapterLocks.size]
        lock.withLock {
            currentCoroutineContext().ensureActive()
            if (download.held.value || queueState.value.none { it === download }) return@withLock
            try {
                download.httpStatus = null
                download.failedPage = null
                downloadChapter(download)
                if (download.status == Download.State.DOWNLOADED) {
                    val done = FinishedChapter(download.manga, download.chapter, download.source.name, download.savedBytes)
                    recent.update { old -> (listOf(done) + old.filterNot { it.chapter.id == done.chapter.id }).take(50) }
                    removeFromQueue(download)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                currentCoroutineContext().ensureActive()
                if (e is HttpException) download.httpStatus = e.code
                val reason = FailureCode.classify(e)
                val until = budget.until(download.manga.source)
                if (e.rateLimit() != null && until > System.currentTimeMillis() && download.throttleCount < 2) {
                    download.throttleCount++
                    download.deferredUntil.value = until
                    store.updateCheckpoint(listOf(download))
                    download.status = Download.State.QUEUE
                } else {
                    logcat(LogPriority.ERROR, e) { "Chapter download failed ($reason)" }
                    markFailed(download, reason)
                    notifier.onError(download)
                }
            }
        }
    }

    /**
     * Destroys the downloader subscriptions.
     */
    private fun cancelDownloaderJob() {
        downloaderJob?.cancel()
        downloaderJob = null
    }

    /**
     * Creates a download object for every chapter and adds them to the downloads queue.
     *
     * @param manga the manga of the chapters to download.
     * @param chapters the list of chapters to download.
     * @param autoStart whether to start the downloader after enqueing the chapters.
     */
    fun queueChapters(manga: Manga, chapters: List<Chapter>, autoStart: Boolean) {
        if (chapters.isEmpty()) return

        val source = sourceManager.get(manga.source) as? HttpSource ?: return
        val wasEmpty = queueState.value.isEmpty()
        val chaptersToQueue = chapters.asSequence().distinctBy { it.id }
            // Filter out those already downloaded.
            .filter { provider.findChapterDir(it.name, it.scanlator, it.url, manga.title, source) == null }
            // Add chapters to queue from the start.
            .sortedByDescending { it.sourceOrder }
            // Filter out those already enqueued.
            .filter { chapter -> queueState.value.none { it.chapter.id == chapter.id } }
            // Create a download for each one.
            .map { Download(source, manga, it) }
            .toList()

        if (chaptersToQueue.isNotEmpty()) {
            addAllToQueue(chaptersToQueue)

            // Start downloader if needed
            if (autoStart && wasEmpty) {
                val queuedDownloads = queueState.value.count { it.source !is UnmeteredSource }
                val maxDownloadsFromSource = queueState.value
                    .groupBy { it.source }
                    .filterKeys { it !is UnmeteredSource }
                    .maxOfOrNull { it.value.size }
                    ?: 0
                if (
                    queuedDownloads > DOWNLOADS_QUEUED_WARNING_THRESHOLD ||
                    maxDownloadsFromSource > CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD
                ) {
                    notifier.onWarning(
                        context.stringResource(
                            MR.strings.download_queue_size_warning,
                            context.stringResource(MR.strings.app_name),
                        ),
                        WARNING_NOTIF_TIMEOUT_MS,
                        NotificationHandler.openUrl(context, LibraryUpdateNotifier.HELP_WARNING_URL),
                    )
                }
                DownloadJob.start(context)
            }
        }
    }

    /**
     * Downloads a chapter.
     *
     * @param download the chapter to be downloaded.
     */
    private suspend fun downloadChapter(download: Download) {
        val mangaDir = directoryLock.withLock {
            provider.getMangaDir(download.manga.title, download.source)
        }.getOrElse {
            markFailed(download, FailureCode.STORAGE)
            notifier.onError(download)
            return
        }

        val availSpace = DiskUtil.getAvailableStorageSpace(mangaDir)
        if (availSpace != -1L && availSpace < MIN_DISK_SPACE) {
            markFailed(download, FailureCode.NO_SPACE)
            notifier.onError(download)
            return
        }

        val chapterDirname = provider.getChapterDirName(
            download.chapter.name,
            download.chapter.scanlator,
            download.chapter.url,
        )
        val expected = download.knownPageCount
        if (expected != null && ChapterFiles.alreadyPublished(mangaDir, chapterDirname, expected)) {
            cache.addChapter(chapterDirname, mangaDir, download.manga)
            download.status = Download.State.DOWNLOADED
            return
        }
        val tmpDir = directoryLock.withLock {
            Staging.open(mangaDir, download, chapterDirname) { store.updateCheckpoint(listOf(download)) }
        }
        currentCoroutineContext().ensureActive()
        download.status = Download.State.DOWNLOADING
        val storage = VerifiedStorage()
        storage.repairPages(tmpDir) { download.failedPage = it }
        val saved = ChapterFiles.recover(tmpDir, download.savedNames)
        val writer = PageWriter(tmpDir, storage)
        val readerPages by lazy {
            try {
                chapterCache.getPageListFromCache(download.chapter)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                emptyList()
            }
        }
        val images = ChapterTransfer(
            download = download,
            parallelism = downloadPreferences.limits().sourceRequests,
            pageList = {
                try {
                    budget.run(download.manga.source, downloadPreferences.limits()) {
                        download.source.getPageList(download.chapter.toSChapter())
                    }
                } catch (e: Exception) {
                    if (e is CancellationException || e is HttpException || e is SecurityException) throw e
                    throw DownloadProblem(FailureCode.PAGE_LIST, e)
                }
            },
            cachedPage = { page, count ->
                val stem = ChapterFiles.prefix(page.number, count)
                val candidates = listOfNotNull(
                    download.readerImages[page.number],
                    readerImageUrl(readerPages, count, page.index),
                    page.imageUrl?.takeIf { it.isNotBlank() },
                ).distinct()
                // These are local lookup keys only. Never send an older signed reader URL to the network.
                candidates.firstNotNullOfOrNull { fromReaderCache(it, writer, stem) }
                    ?.let { preparePage(tmpDir, it, stem) }
            },
            fetch = { page, count -> fetchPage(page, download, tmpDir, writer, count) },
            checkpoint = { store.updateCheckpoint(listOf(download)) },
            progress = {
                val active = queueState.value.filter { it.status == Download.State.DOWNLOADING }
                if (active.isNotEmpty()) notifier.onProgressChange(download, active)
            },
        ).run(saved)
        currentCoroutineContext().ensureActive()
        val metadata = try {
            if (mangaDir.findFile(VerifiedStorage.chapterReceipt(chapterDirname)) == null) {
                createComicInfoFile(tmpDir, download.manga, download.chapter, download.source)
            }
            tmpDir.findFile(COMIC_INFO_FILE)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            currentCoroutineContext().ensureActive()
            logcat(LogPriority.WARN, e) { "Skipping unavailable chapter metadata" }
            tmpDir.findFile(COMIC_INFO_FILE)?.delete()
            null
        }
        currentCoroutineContext().ensureActive()
        try {
            // Always finish a pending local copy in the format it started in.
            val cbz = "$chapterDirname.cbz"
            val asArchive = when {
                mangaDir.document(VerifiedStorage.chapterReceipt(cbz)) != null -> true
                mangaDir.document(VerifiedStorage.chapterReceipt(chapterDirname)) != null -> false
                else -> downloadPreferences.saveChaptersAsCBZ.get()
            }
            if (asArchive) {
                ChapterFiles.archive(mangaDir, cbz, download.chapter.id, images + listOfNotNull(metadata), storage)
                runCatching { tmpDir.delete() }
            } else {
                ChapterFiles.cleanDirectory(tmpDir, images)
                DiskUtil.createNoMediaFile(tmpDir, context)
                val extras = listOfNotNull(tmpDir.findFile(".nomedia"), metadata)
                storage.publishFolder(mangaDir, tmpDir, chapterDirname, extras + images)
            }
        } catch (e: IOException) {
            if (e is DownloadProblem) throw e
            throw DownloadProblem(if (FailureCode.noSpace(e)) FailureCode.NO_SPACE else FailureCode.ARCHIVE, e)
        }
        // Once published, a concurrent pause must not strand a completed chapter in the queue.
        withContext(NonCancellable) {
            cache.addChapter(chapterDirname, mangaDir, download.manga)
            download.status = Download.State.DOWNLOADED
        }
    }

    private suspend fun <T> requestPage(block: suspend () -> T): T = try {
        block()
    } catch (e: Exception) {
        if (e is CancellationException || e is SecurityException) throw e
        currentCoroutineContext().ensureActive()
        val cause = when (FailureCode.classify(e)) {
            FailureCode.INPUT_OUTPUT, FailureCode.OTHER -> DownloadProblem(FailureCode.SOURCE, e)
            else -> e
        }
        throw PageRequestFailure(cause)
    }

    private suspend fun fromReaderCache(url: String, writer: PageWriter, stem: String): UniFile? {
        return chapterCache.openImage(url)?.use { snapshot ->
            writer.cached(stem, snapshot.getInputStream(0), snapshot.getLength(0))
        }
    }

    private suspend fun fetchPage(
        page: Page,
        download: Download,
        dir: UniFile,
        writer: PageWriter,
        count: Int,
    ): List<UniFile> {
        val stem = ChapterFiles.prefix(page.number, count)
        download.readerImages[page.number]?.let { local ->
            fromReaderCache(local, writer, stem)?.let { return preparePage(dir, it, stem) }
        }
        if (page.imageUrl.isNullOrBlank()) {
            page.status = Page.State.LoadPage
            page.imageUrl = budget.run(download.manga.source, downloadPreferences.limits()) {
                requestPage { download.source.getImageUrl(page) }
            }
        }
        val url = page.imageUrl?.takeIf { it.isNotBlank() }
            ?: throw PageRequestFailure(DownloadProblem(FailureCode.SOURCE))
        currentCoroutineContext().ensureActive()
        val image = fromReaderCache(url, writer, stem) ?: run {
            page.status = Page.State.DownloadImage
            page.progress = 0
            budget.run(download.manga.source, downloadPreferences.limits()) {
                val response = requestPage { download.source.getImage(page) }
                if (response.code == 200) {
                    val length = response.body.contentLength()
                    if (length > 0L) download.expectedBytes[page.number] = length
                }
                var transferred = 0L
                try {
                    writer.response(stem, response) {
                        transferred += it
                        download.receivedBytes.addAndGet(it.toLong())
                        download.bytesInFlight.addAndGet(it.toLong())
                    }
                } finally {
                    download.bytesInFlight.addAndGet(-transferred)
                }
            }
        }
        return preparePage(dir, image, stem)
    }

    private fun preparePage(dir: UniFile, image: UniFile, stem: String): List<UniFile> {
        if (downloadPreferences.splitTallImages.get()) {
            try {
                return ImageUtil.splitTallImage(dir, image, stem)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.WARN, e) { "Keeping original unsplit page" }
            }
        }
        return listOf(image)
    }

    /**
     * Creates a ComicInfo.xml file inside the given directory.
     */
    private suspend fun createComicInfoFile(
        dir: UniFile,
        manga: Manga,
        chapter: Chapter,
        source: HttpSource,
    ) {
        val categories = getCategories.await(manga.id).map { it.name.trim() }.takeUnless { it.isEmpty() }
        val urls = getTracks.await(manga.id)
            .mapNotNull { track ->
                track.remoteUrl.takeUnless { url -> url.isBlank() }?.trim()
            }
            .plus(source.getChapterUrl(chapter.toSChapter()).trim())
            .distinct()

        val comicInfo = getComicInfo(
            manga,
            chapter,
            urls,
            categories,
            source.name,
        )

        // Remove the old file
        dir.findFile(COMIC_INFO_FILE)?.delete()
        dir.createFile(COMIC_INFO_FILE)!!.openOutputStream().use {
            val comicInfoString = xml.encodeToString(ComicInfo.serializer(), comicInfo)
            it.write(comicInfoString.toByteArray())
        }
    }

    /**
     * Returns true if all the queued downloads are in DOWNLOADED or ERROR state.
     */
    private fun areAllDownloadsFinished(): Boolean {
        return queueState.value.none { it.status.value <= Download.State.DOWNLOADING.value }
    }

    private fun markFailed(download: Download, reason: FailureCode) {
        download.failure = reason
        store.updateCheckpoint(listOf(download))
        download.status = Download.State.ERROR
    }

    @Synchronized
    private fun addAllToQueue(downloads: List<Download>) {
        _queueState.update { existing ->
            val ids = existing.mapTo(mutableSetOf()) { it.chapter.id }
            val additions = downloads.filter { ids.add(it.chapter.id) }
            additions.forEach { download ->
                download.status = if (download.failure != null) Download.State.ERROR else Download.State.QUEUE
            }
            store.addAll(additions)
            existing + additions
        }
        wake()
    }

    @Synchronized
    private fun removeFromQueue(download: Download) {
        _queueState.update {
            store.remove(download)
            if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                download.status = Download.State.NOT_DOWNLOADED
            }
            it - download
        }
    }

    @Synchronized
    private fun removeFromQueueIf(predicate: (Download) -> Boolean) {
        _queueState.update { queue ->
            val downloads = queue.filter { predicate(it) }
            store.removeAll(downloads)
            downloads.forEach { download ->
                if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                    download.status = Download.State.NOT_DOWNLOADED
                }
            }
            queue - downloads
        }
        wake()
    }

    fun removeFromQueue(chapters: List<Chapter>) {
        val chapterIds = chapters.map { it.id }
        removeFromQueueIf { it.chapter.id in chapterIds }
    }

    fun removeFromQueue(manga: Manga) {
        removeFromQueueIf { it.manga.id == manga.id }
    }

    private fun internalClearQueue(reordering: Boolean = false) {
        _queueState.update {
            it.forEach { download ->
                if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                    download.status = Download.State.NOT_DOWNLOADED
                }
            }
            if (reordering) store.removeAll(it) else store.clear()
            emptyList()
        }
    }

    @Synchronized
    fun updateQueue(downloads: List<Download>) {
        val wasRunning = isRunning

        if (downloads.isEmpty()) {
            clearQueue()
            stop()
            return
        }

        pause()
        internalClearQueue(reordering = true)
        addAllToQueue(downloads)

        if (wasRunning) {
            start()
        }
    }

    companion object {
        const val TMP_DIR_SUFFIX = "_tmp"
        const val WARNING_NOTIF_TIMEOUT_MS = 30_000L
        const val CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD = 15
        private const val DOWNLOADS_QUEUED_WARNING_THRESHOLD = 30
    }
}

// Arbitrary minimum required space to start a download: 200 MB
private const val MIN_DISK_SPACE = 200L * 1024 * 1024
