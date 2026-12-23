import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Sadscans"
    versionCode = 4
    contentWarning = ContentWarning.MIXED

    source {
        lang = "tr"
        baseUrl = "https://sadscans.net"
    }

    deeplink {
        path("/seriler/..*")
    }
}

dependencies {
    implementation(project(":lib:textinterceptor"))
}
