import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.exampro.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.exampro.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 27
        versionName = "5.1.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_FILE")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Package the web pages inside the APK (assets/web)
abstract class CopyWebContent : DefaultTask() {
    @get:InputFiles
    abstract val content: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @TaskAction
    fun copy() {
        fs.sync {
            into(outputDir.get().dir("web"))
            content.files.forEach { file ->
                if (file.isDirectory) from(file) { into(file.name) } else from(file)
            }
        }
    }
}

val copyWebContent = tasks.register<CopyWebContent>("copyWebContent") {
    content.from(listOf("index.html", "exams.json", "404.html", "manifest.json", "exams").map { rootProject.file(it) })
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyWebContent, CopyWebContent::outputDir)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
}