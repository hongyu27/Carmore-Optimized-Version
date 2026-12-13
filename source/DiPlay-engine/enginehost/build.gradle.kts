plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.carmore.app"
    compileSdk { version = release(37) }

    defaultConfig {
        // Only this module's classes.dex is merged into the CarMore shell by
        // 打包脚本/repack_release_candidate.py; the applicationId is not shipped.
        applicationId = "com.carmore.engine"
        minSdk = 24
        targetSdk = 28
        versionCode = 114
        versionName = "v1.1-R43"
    }

    buildTypes {
        release {
            optimization { enable = true }
            proguardFiles("src/main/keepRules/rules.keep")
        }
    }

    lint {
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":shared"))
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.17")
}
