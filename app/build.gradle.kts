plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.fenixasistente.app"
    // Compose actual exige compilar contra la API 37; el objetivo sigue siendo Android 16 (36).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.fenixasistente.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 4
        versionName = "1.2.0"

        // Enlace de donaciones (Ko-fi) SOLO para el APK de GitHub: ./gradlew assembleRelease -Pdonar=https://ko-fi.com/…
        // El AAB de Play se compila sin -Pdonar: Google Play prohíbe enlaces a pagos externos.
        val donar = providers.gradleProperty("donar").getOrElse("")
        require(donar.isEmpty() || Regex("https://ko-fi\\.com/[A-Za-z0-9_]+").matches(donar)) { "-Pdonar debe ser https://ko-fi.com/usuario" }
        buildConfigField("String", "ENLACE_DONAR", "\"$donar\"")

        // El Motorola Edge 50 Fusion es arm64; no compilamos otras arquitecturas.
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DANDROID_STL=c++_shared")
                cppFlags += listOf("-O3")
            }
        }
    }

    ndkVersion = "30.0.16248370"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    buildTypes {
        release {
            // 1.0: sin R8 para no romper JNA (Vosk) ni JNI (llama.cpp). Sin firma: Juan firma el AAB en su PC.
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    packaging {
        // angus-mail y jakarta.* traen cada uno su LICENSE.md/NOTICE.md; las licencias van en assets/licencias.txt.
        resources.excludes += listOf("META-INF/LICENSE.md", "META-INF/NOTICE.md")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric (pruebas de la base de datos) necesita los recursos de Android.
        unitTests.isIncludeAndroidResources = true
        // Prueba opcional de llama.cpp en el PC (ver LlamaNativoIntegracionTest).
        unitTests.all { prueba ->
            System.getenv("FENIX_LIB_HOST")?.let {
                prueba.systemProperty("java.library.path", it)
                prueba.systemProperty("fenix.libHost", it)
            }
            prueba.environment("FENIX_MODELO", System.getenv("FENIX_MODELO") ?: "")
            prueba.testLogging { showStandardStreams = true }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)
    implementation(project(":nucleo"))
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.vosk.android)
    implementation(libs.billing.ktx)
    // Billing trae fragment 1.1.0; registerForActivityResult necesita 1.3.0 o más.
    implementation(libs.androidx.fragment)
    // «Mi panel»: lee por IMAP (solo lectura) el borrador del panel en Gmail, igual que el PC.
    implementation(libs.angus.mail)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.greenmail)
    // Pruebas de pantalla con Robolectric (y la captura de «Mi panel»). Sin alias en el catálogo: gradle/ no se toca.
    testImplementation(platform(libs.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation(libs.slf4j.nop) // GreenMail registra con slf4j; en las pruebas, sin ruido
}
