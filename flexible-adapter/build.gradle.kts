// Orpheus Manga builds the pinned FlexibleAdapter sources without JitPack.
plugins {
    alias(mihonx.plugins.android.library)
}

android {
    buildFeatures.buildConfig = true
    defaultConfig.buildConfigField("String", "VERSION_NAME", "\"5.1.0-c8013533\"")
    namespace = "eu.davidea.flexibleadapter"
}

dependencies {
    implementation(libs.androidx.recyclerView)
}
