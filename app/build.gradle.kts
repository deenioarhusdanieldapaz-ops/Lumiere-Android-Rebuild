import java.util.jar.JarFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "app.lumiere.lifemanager"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.lumiere.lifemanager"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    room {
        schemaDirectory("$projectDir/schemas")
    }
}

tasks.register("verifyRoomSchemaExport") {
    dependsOn("kspDebugKotlin", "copyRoomSchemas")

    doLast {
        val kspTask = tasks.named("kspDebugKotlin").get()
        val providersGetter = kspTask.javaClass.methods
            .firstOrNull { it.name == "getCommandLineArgumentProviders" }
        val argumentProvidersValue = providersGetter?.invoke(kspTask)
        val argumentProviders = when (argumentProvidersValue) {
            is Iterable<*> -> argumentProvidersValue
            null -> null
            else -> {
                val getOrNullMethod = argumentProvidersValue.javaClass.methods
                    .firstOrNull { it.name == "getOrNull" && it.parameterCount == 0 }
                getOrNullMethod?.invoke(argumentProvidersValue) as? Iterable<*>
            }
        }
        val providerList: List<*> = argumentProviders?.toList() ?: emptyList<Any?>()
        logger.lifecycle(
            "ROOM_SCHEMA_DIAGNOSTIC: argument provider container=" +
                (argumentProvidersValue?.javaClass?.name ?: "unavailable")
        )
        val roomArguments = providerList.flatMap { provider: Any? ->
            val argumentsMethod = provider?.javaClass?.methods
                ?.firstOrNull { it.name == "asArguments" && it.parameterCount == 0 }
            val arguments = argumentsMethod?.invoke(provider) as? Iterable<*>
            arguments?.filterIsInstance<String>() ?: emptyList()
        }.filter { argument -> argument.contains("room.internal.schema") }
        val kspTwoTaskClass = runCatching {
            Class.forName(
                "com.google.devtools.ksp.gradle.KspAATask",
                false,
                kspTask.javaClass.classLoader
            )
        }.getOrNull()
        val taskHierarchy = generateSequence(kspTask.javaClass as Class<*>?) { it.superclass }
            .map { it.name }
            .toList()
        val providerTypes = providerList.mapNotNull { it?.javaClass?.name }
        val processorAccessors = kspTask.javaClass.methods
            .map { it.name }
            .filter {
                it.contains("processor", ignoreCase = true) ||
                    it.contains("plugin", ignoreCase = true)
            }
            .distinct()
            .sorted()
        logger.lifecycle("ROOM_SCHEMA_DIAGNOSTIC: KSP task=${kspTask.javaClass.name}")
        logger.lifecycle("ROOM_SCHEMA_DIAGNOSTIC: KSP task hierarchy=$taskHierarchy")
        logger.lifecycle(
            "ROOM_SCHEMA_DIAGNOSTIC: KSP2 class available=${kspTwoTaskClass != null}, " +
                "task assignable=${kspTwoTaskClass?.isAssignableFrom(kspTask.javaClass) == true}"
        )
        logger.lifecycle("ROOM_SCHEMA_DIAGNOSTIC: argument provider types=$providerTypes")
        logger.lifecycle("ROOM_SCHEMA_DIAGNOSTIC: processor/plugin accessors=$processorAccessors")
        logger.lifecycle("ROOM_SCHEMA_DIAGNOSTIC: Room KSP arguments=$roomArguments")

        val processorConfiguration = configurations.findByName("kspDebug")
        logger.lifecycle(
            "ROOM_SCHEMA_DIAGNOSTIC: kspDebug configuration exists=${processorConfiguration != null}"
        )
        val processorFiles = processorConfiguration?.resolve().orEmpty()
        val roomCompilerFiles = processorFiles.filter {
            it.name.startsWith("room-compiler-") && it.extension == "jar"
        }
        logger.lifecycle(
            "ROOM_SCHEMA_DIAGNOSTIC: resolved KSP processor files=${processorFiles.map { it.name }.sorted()}"
        )
        logger.lifecycle(
            "ROOM_SCHEMA_DIAGNOSTIC: resolved Room compiler jars=${roomCompilerFiles.map { it.name }}"
        )
        roomCompilerFiles.forEach { compilerJar ->
            JarFile(compilerJar).use { jar ->
                val serviceEntries = jar.entries().asSequence()
                    .filter { it.name.startsWith("META-INF/services/") }
                    .toList()
                serviceEntries.forEach { entry ->
                    val serviceContent = jar.getInputStream(entry).bufferedReader().use { it.readText() }
                    logger.lifecycle(
                        "ROOM_SCHEMA_DIAGNOSTIC: service descriptor ${entry.name}=${serviceContent.trim().replace("\\n", ";")}"
                    )
                }
                val providerClassEntries = jar.entries().asSequence()
                    .filter {
                        !it.isDirectory &&
                            it.name.endsWith(".class") &&
                            (it.name.contains("RoomProcessor") || it.name.contains("ProcessorProvider"))
                    }
                    .map { it.name }
                    .toList()
                logger.lifecycle(
                    "ROOM_SCHEMA_DIAGNOSTIC: Room compiler provider classes=$providerClassEntries"
                )
            }
        }
        if (roomCompilerFiles.isEmpty()) {
            throw GradleException(
                "Room KSP processor artifact is absent from the resolved kspDebug configuration."
            )
        }

        val copyTask = tasks.findByName("copyRoomSchemas")
        val copyTaskClass = copyTask?.javaClass
        val copyInputGetter = copyTaskClass?.methods
            ?.firstOrNull {
                it.name == "getVariantSchemaOutputDirectories" && it.parameterCount == 0
            }
        val copyInputs = runCatching {
            val collection = copyInputGetter?.invoke(copyTask)
            val filesGetter = collection?.javaClass?.methods
                ?.firstOrNull { it.name == "getFiles" && it.parameterCount == 0 }
            (filesGetter?.invoke(collection) as? Set<*>)
                ?.map { it.toString() }
                ?: emptyList()
        }.getOrElse { listOf("inspection-error:${it.javaClass.simpleName}:${it.message}") }
        logger.lifecycle(
            "ROOM_SCHEMA_DIAGNOSTIC: copy task=${copyTaskClass?.name ?: "missing"}, " +
                "schema input directories=$copyInputs"
        )

        val generatedSchemaDir = layout.buildDirectory
            .dir("intermediates/room/schemas/kspDebugKotlin")
            .get().asFile
        val generatedSchemaFiles = if (generatedSchemaDir.exists()) {
            generatedSchemaDir.walkTopDown().filter { it.isFile }.map { it.relativeTo(generatedSchemaDir).path }.toList()
        } else {
            emptyList()
        }
        logger.lifecycle("ROOM_SCHEMA_DIAGNOSTIC: generated output exists=${generatedSchemaDir.exists()}, files=$generatedSchemaFiles")

        val schemaFile = layout.projectDirectory
            .file("schemas/debug/app.lumiere.lifemanager.AppDatabase/10.json")
            .asFile
        if (!schemaFile.isFile) {
            throw GradleException("Room schema export missing after KSP/copy: ${schemaFile.path}; see ROOM_SCHEMA_DIAGNOSTIC above")
        }

        val root = groovy.json.JsonSlurper().parse(schemaFile) as? Map<*, *>
            ?: throw GradleException("Room schema JSON root is invalid")
        val database = root["database"] as? Map<*, *>
            ?: throw GradleException("Room schema database object is missing")
        if (database["version"] != 10) {
            throw GradleException("Room schema version must be 10")
        }
        val identityHash = database["identityHash"] as? String
            ?: throw GradleException("Room schema identityHash is missing")
        val setupQueries = database["setupQueries"] as? List<*>
            ?: throw GradleException("Room schema setupQueries are missing")
        val setupSql = setupQueries.filterIsInstance<String>()
            .firstOrNull { it.startsWith("INSERT OR REPLACE INTO room_master_table") }
            ?: throw GradleException("Room master identity setup query is missing")
        val setupHash = Regex("""VALUES\(42, '([0-9a-f]{32})'\)""")
            .find(setupSql)?.groupValues?.get(1)

        if (!Regex("[0-9a-f]{32}").matches(identityHash) ||
            identityHash == "pending-room-export" ||
            setupHash != identityHash
        ) {
            throw GradleException("Room schema identityHash is provisional or inconsistent")
        }

        val entities = database["entities"] as? List<*>
            ?: throw GradleException("Room schema entities are missing")
        val formDraft = entities.filterIsInstance<Map<*, *>>()
            .firstOrNull { it["tableName"] == "form_drafts" }
            ?: throw GradleException("Room schema does not contain form_drafts")
        val indices = formDraft["indices"] as? List<*>
            ?: throw GradleException("form_drafts indices are missing")
        val indexNames = indices.filterIsInstance<Map<*, *>>()
            .mapNotNull { it["name"] as? String }
            .toSet()
        val requiredIndices = setOf(
            "index_form_drafts_moduleId_status_updatedAtEpochMillis",
            "index_form_drafts_expiresAtEpochMillis_status"
        )
        if (!indexNames.containsAll(requiredIndices)) {
            throw GradleException("Room schema form_drafts indices do not match the migration")
        }

        logger.lifecycle("ROOM SCHEMA 10 VERIFIED: identity hash, setup query, table and indices.")
    }
}

tasks.configureEach {
    if (name == "assembleDebug" || name == "testDebugUnitTest" || name == "lintDebug") {
        dependsOn("verifyRoomSchemaExport")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
