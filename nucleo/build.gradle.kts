// Núcleo de Fénix sin Android: lo comparten la app del celular (:app) y la del PC (:pc).
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(21) }

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    api(libs.okhttp)
    // Solo las anotaciones de Room (@Entity, @Dao…): las entidades y DAOs viven aquí; la base de datos, en cada app.
    api(libs.androidx.room.common)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
