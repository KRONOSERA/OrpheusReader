package tachiyomi.domain.release.interactor

import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.model.ReleaseVersion
import tachiyomi.domain.release.model.UpdateFailure
import tachiyomi.domain.release.model.UpdateProblem
import tachiyomi.domain.release.service.ReleaseService

class GetApplicationRelease(private val service: ReleaseService) {
    data class Arguments(val versionName: String, val includeBeta: Boolean)

    suspend fun await(arguments: Arguments): Release? {
        if (ReleaseVersion.parse(arguments.versionName) == null) throw UpdateFailure(UpdateProblem.PACKAGE)
        return service.latest(arguments)?.takeIf { it.eligible(arguments.versionName, arguments.includeBeta) }
    }
}
