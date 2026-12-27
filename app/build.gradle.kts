import com.android.build.api.artifact.SingleArtifact
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "io.github.jack4b.lekkos"
    // Compose 1.13 i Coil 3.7 wymagają API 37.1 lub nowszego.
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "io.github.jack4b.lekkos"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"
    }

    // Polski jest językiem domyślnym (res/values), angielski leży w res/values-en.
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("pl", "en")
    }

    signingConfigs {
        // Stały klucz testowy w repozytorium: kolejne buildy z CI instalują się jako aktualizacja,
        // bez odinstalowania (czyli bez utraty kopii). Nie jest tajny i nie nadaje się do dystrybucji.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        System.getenv("LEKKOS_KEYSTORE")?.takeIf { it.isNotBlank() }?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("LEKKOS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("LEKKOS_KEY_ALIAS")
                keyPassword = System.getenv("LEKKOS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
        compose = true
    }

    packaging.resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin")

    lint {
        warningsAsErrors = true
        abortOnError = true
        // targetSdk 36 jest świadomym wyborem z założeń projektu; wersje bibliotek pilnuje katalog.
        disable += setOf("OldTargetApi", "GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "2g"
            it.systemProperty("lekkos.assets", file("src/main/assets").absolutePath)
            // Robolectric pobiera obrazy Androida sam, poza Gradle, więc potrzebuje tego samego lustra.
            it.systemProperty("robolectric.dependency.repo.id", "central-mirror")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
        }
    }
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
    compilerOptions.allWarningsAsErrors = true
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.framework)
    ksp(libs.androidx.room.compiler)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    testImplementation(testFixtures(project(":core")))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.core)
    testImplementation(libs.turbine)
    debugImplementation(libs.compose.ui.test.manifest)
}

/** Obietnica „100% offline” sprawdzana na manifeście po scaleniu z bibliotekami, a nie na słowo. */
abstract class VerifyOffline : DefaultTask() {
    @get:InputFile
    abstract val manifest: RegularFileProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val text = manifest.get().asFile.readText()
        val permissions = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(text).map { it.groupValues[1] }.toList()
        val forbidden = permissions.filter { it.startsWith("android.permission.") && ("INTERNET" in it || "NETWORK" in it || "WIFI" in it) }
        check(forbidden.isEmpty()) { "Aplikacja miała działać offline, a manifest żąda: $forbidden" }
        report.get().asFile.writeText(permissions.sorted().joinToString("\n", postfix = "\n"))
    }
}

androidComponents.onVariants { variant ->
    val name = variant.name.replaceFirstChar(Char::uppercase)
    val verify = tasks.register<VerifyOffline>("verify${name}Offline") {
        group = "verification"
        description = "Przerywa build, jeśli scalony manifest zawiera uprawnienia sieciowe."
        manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
        report = layout.buildDirectory.file("reports/permissions/${variant.name}.txt")
    }
    tasks.matching { it.name == "assemble$name" }.configureEach { dependsOn(verify) }
}
