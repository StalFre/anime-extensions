import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

yuzono {
    name = "DwAnime"
    versionCode = 2
    contentWarning = ContentWarning.MIXED
    libVersion = "16"

    source {
        lang = "es"
        baseUrl = "https://dw-anime.net"
    }
}

dependencies {
    implementation(project(":lib:megaextractor"))
}
