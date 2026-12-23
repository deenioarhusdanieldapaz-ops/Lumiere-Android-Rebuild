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
    dependsOn("kspDebugKotlin")

    doLast {
        val schemaFile = layout.projectDirectory
            .file("schemas/app.lumiere.lifemanager.AppDatabase/10.json")
            .asFile
        if (!schemaFile.isFile) {
            throw GradleException("Tracked Room schema 10 is missing: ${schemaFile.path}")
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
            setupHash != identityHash
        ) {
            throw GradleException("Room schema identityHash is missing or inconsistent")
        }

        val generatedSources = fileTree(layout.buildDirectory.get().asFile) {
            include("generated/ksp/**/AppDatabase_Impl.java")
            include("generated/ksp/**/AppDatabase_Impl.kt")
        }.files
        if (generatedSources.isEmpty()) {
            throw GradleException(
                "KSP did not generate AppDatabase_Impl; Room schema cannot be cross-checked."
            )
        }

        val generatedHashPresent = generatedSources.any { source ->
            source.readText().contains(identityHash)
        }
        if (!generatedHashPresent) {
            throw GradleException(
                "Generated Room implementation does not contain the identity hash from " +
                    "app/schemas/10.json. Sources=${generatedSources.map { it.path }}"
            )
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

        logger.lifecycle(
            "ROOM SCHEMA 10 VERIFIED: generated implementation hash, version, table and indices."
        )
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
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
