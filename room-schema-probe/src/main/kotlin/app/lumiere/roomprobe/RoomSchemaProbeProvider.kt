package app.lumiere.roomprobe

import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSDeclaration

class RoomSchemaProbeProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor {
        val roomOptions = environment.options
            .filterKeys { it.startsWith("room.") }
            .toSortedMap()

        environment.logger.warn(
            "ROOM_SCHEMA_PROBE: processor environment room options=$roomOptions"
        )

        return object : SymbolProcessor {
            private var reportedDatabase = false

            override fun process(resolver: Resolver): List<KSAnnotated> {
                if (!reportedDatabase) {
                    val databases = resolver
                        .getSymbolsWithAnnotation("androidx.room.Database")
                        .toList()

                    databases.forEach { symbol ->
                        val databaseAnnotation = symbol.annotations.firstOrNull {
                            it.shortName.asString() == "Database"
                        }
                        val arguments = databaseAnnotation?.arguments
                            ?.associate { argument ->
                                argument.name?.asString().orEmpty() to argument.value
                            }
                            ?.toSortedMap()

                        val declaration = symbol as? KSDeclaration
                        val databaseName = declaration?.qualifiedName?.asString()
                            ?: declaration?.simpleName?.asString()
                            ?: "<unknown>"

                        environment.logger.warn(
                            "ROOM_SCHEMA_PROBE: database=$databaseName, " +
                                "annotation arguments=$arguments"
                        )
                    }

                    environment.logger.warn(
                        "ROOM_SCHEMA_PROBE: database symbol count=${databases.size}"
                    )
                    reportedDatabase = true
                }

                return emptyList()
            }
        }
    }
}
