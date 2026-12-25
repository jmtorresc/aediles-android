plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.jamonete.aediles"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.jamonete.aediles"
        minSdk = 26
        targetSdk = 36
        versionCode = 21
        versionName = "0.17.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Esquema de la redirección OAuth (Api/config/aediles.php: com.jamonete.aediles:/oauth/callback)
        manifestPlaceholders["appAuthRedirectScheme"] = "com.jamonete.aediles"
    }

    // Firma de publicación tomada del entorno, nunca del repositorio (docs/publicacion.md). Sin
    // AEDILES_KEYSTORE el APK y el AAB de publicación salen sin firmar, como en la CI.
    val releaseKeystore = providers.environmentVariable("AEDILES_KEYSTORE").orNull
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                fun required(name: String) = providers.environmentVariable(name).orNull
                    ?: throw GradleException("Falta la variable de entorno $name para firmar la versión de publicación")
                storeFile = file(releaseKeystore)
                storePassword = required("AEDILES_KEYSTORE_PASSWORD")
                keyAlias = required("AEDILES_KEY_ALIAS")
                keyPassword = providers.environmentVariable("AEDILES_KEY_PASSWORD").orNull ?: storePassword
            }
        }
    }

    buildTypes {
        debug {
            // En depuración se propone el servidor de desarrollo (con `adb reverse tcp:8000 tcp:8000`)
            buildConfigField("String", "DEFAULT_SERVER", "\"http://localhost:8000\"")
            buildConfigField("boolean", "LOG_AUTH_URL", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "DEFAULT_SERVER", "\"\"")
            buildConfigField("boolean", "LOG_AUTH_URL", "false")
            signingConfig = signingConfigs.findByName("release")
        }
        // La de publicación (mismo R8 y mismos recursos reducidos) firmada con la clave de depuración
        // y con el servidor de desarrollo, para probar el código reducido en el emulador antes de
        // publicar. No se distribuye: permite HTTP hacia el propio equipo (src/qa/res/xml).
        create("qa") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            buildConfigField("String", "DEFAULT_SERVER", "\"http://localhost:8000\"")
            buildConfigField("boolean", "LOG_AUTH_URL", "true")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Idiomas por aplicación (Ajustes del sistema → Idioma de la aplicación)
        generateLocaleConfig = true
    }

    lint {
        abortOnError = true
        checkDependencies = true
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Lint recorre también build/, donde KSP crea y borra copias temporales mientras trabaja: si
// coinciden, lint falla con un FileNotFoundException. El KSP de publicación espera a que termine.
tasks.matching { it.name == "kspReleaseKotlin" || it.name == "kspQaKotlin" }.configureEach {
    mustRunAfter(tasks.matching { it.name.startsWith("lintAnalyzeDebug") })
}

// ---- Licencias de terceros (build-aux/licenses.py) ------------------------------------------
// Lo que de verdad va en el paquete de publicación: los módulos de `releaseRuntimeClasspath`, con
// los transitivos. `thirdPartyModules` los lista para el script, que escribe el inventario con sus
// licencias en `src/main/assets/third_party_licenses.json`; y `verifyThirdPartyLicenses`, antes
// de cualquier compilación, falla si ese inventario ya no corresponde a las dependencias.

abstract class ThirdPartyTask : DefaultTask() {
    @get:Input
    abstract val root: Property<org.gradle.api.artifacts.result.ResolvedComponentResult>

    /** `grupo:artefacto:versión` de cada módulo externo del grafo, ordenados. */
    protected fun modules(): List<String> {
        val seen = mutableSetOf<org.gradle.api.artifacts.result.ResolvedComponentResult>()
        val pending = ArrayDeque(listOf(root.get()))
        val found = sortedSetOf<String>()
        while (pending.isNotEmpty()) {
            val component = pending.removeFirst()
            if (!seen.add(component)) continue
            (component.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier)?.let { found += "${it.group}:${it.module}:${it.version}" }
            component.dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>().forEach { pending += it.selected }
        }
        return found.toList()
    }
}

abstract class ThirdPartyModules : ThirdPartyTask() {
    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() = output.get().asFile.writeText(modules().joinToString("\n", postfix = "\n"))
}

abstract class VerifyThirdPartyLicenses : ThirdPartyTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val inventory: RegularFileProperty

    @TaskAction
    fun verify() {
        val json = groovy.json.JsonSlurper().parse(inventory.get().asFile) as Map<*, *>
        val listed = (json["libraries"] as List<*>).flatMap { (it as Map<*, *>)["artifacts"] as List<*> }.map { it.toString() }.toSortedSet()
        val current = modules().toSortedSet()
        if (listed != current) {
            val missing = (current - listed).joinToString("\n") { "  + $it" }
            val stale = (listed - current).joinToString("\n") { "  - $it" }
            throw GradleException(
                "Las licencias de terceros no corresponden a las dependencias de publicación. " +
                    "Regenera el inventario con `python3 build-aux/licenses.py` y revisa la diferencia:\n" +
                    listOf(missing, stale).filter { it.isNotEmpty() }.joinToString("\n"),
            )
        }
    }
}

val releaseGraph = provider { configurations.getByName("releaseRuntimeClasspath") }.flatMap { it.incoming.resolutionResult.rootComponent }

tasks.register<ThirdPartyModules>("thirdPartyModules") {
    description = "Lista los módulos del paquete de publicación para build-aux/licenses.py"
    root = releaseGraph
    output = layout.buildDirectory.file("third-party/modules.txt")
}

val verifyThirdPartyLicenses = tasks.register<VerifyThirdPartyLicenses>("verifyThirdPartyLicenses") {
    description = "Comprueba que el inventario de licencias de terceros corresponde a las dependencias"
    root = releaseGraph
    inventory = layout.projectDirectory.file("src/main/assets/third_party_licenses.json")
}

tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyThirdPartyLicenses) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.browser)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    implementation(libs.appauth)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.commonmark)
    implementation(libs.commonmark.strikethrough)
    implementation(libs.commonmark.tasks)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}
