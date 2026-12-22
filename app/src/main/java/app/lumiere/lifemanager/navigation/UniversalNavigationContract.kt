package app.lumiere.lifemanager.navigation

import java.util.Collections

private const val CURRENT_NAVIGATION_CONTRACT_VERSION = 1
private const val MAX_ARGUMENTS = 16
private const val MAX_ARGUMENT_KEY_LENGTH = 64
private const val MAX_ARGUMENT_STRING_LENGTH = 256
private val IDENTIFIER = Regex("[A-Za-z][A-Za-z0-9._:-]{0,127}")
private val ARGUMENT_KEY = Regex("[A-Za-z][A-Za-z0-9_]{0,63}")
private val FORBIDDEN_ARGUMENT_KEY = Regex(
    ".*(password|passwd|credential|token|secret|payload|content|body|biometric|privatekey).*",
    RegexOption.IGNORE_CASE
)

/** Privacy classification required before a destination can be opened. */
enum class NavigationLevel { L0, L1, L2, L3 }

/** Stable semantic category; this does not imply authorization or availability. */
enum class NavigationDestinationType {
    GLOBAL, MODULE, COLLECTION, DETAIL, CREATE, EDIT, REVIEW, APPROVAL, SYSTEM
}

enum class NavigationReturnPolicy {
    KEEP_ORIGIN, RETURN_TO_PARENT, RETURN_TO_ROOT, NO_RETURN
}

enum class NavigationRestorationPolicy {
    RESTORE_EXACT, RESTORE_PARENT, RESTORE_SAFE_ROOT, RESTORE_NONE
}

enum class NavigationArgumentType { STRING, LONG, INT, BOOLEAN }

/** Primitive, bounded navigation values only. Never place domain objects or sensitive content here. */
sealed interface NavigationArgumentValue {
    val type: NavigationArgumentType

    data class Text(val value: String) : NavigationArgumentValue {
        override val type = NavigationArgumentType.STRING
    }

    data class Number(val value: Long) : NavigationArgumentValue {
        override val type = NavigationArgumentType.LONG
    }

    data class Integer(val value: Int) : NavigationArgumentValue {
        override val type = NavigationArgumentType.INT
    }

    data class Flag(val value: Boolean) : NavigationArgumentValue {
        override val type = NavigationArgumentType.BOOLEAN
    }
}

/**
 * Immutable argument collection. Keys are deliberately restrictive and values are limited
 * to primitive identifiers/flags; this object is not an authorization token.
 */
class NavigationArguments private constructor(
    private val values: Map<String, NavigationArgumentValue>
) {
    fun asMap(): Map<String, NavigationArgumentValue> = values
    operator fun get(key: String): NavigationArgumentValue? = values[key]

    override fun equals(other: Any?): Boolean =
        other is NavigationArguments && values == other.values

    override fun hashCode(): Int = values.hashCode()

    companion object {
        val EMPTY = NavigationArguments(emptyMap())

        fun create(
            values: Map<String, NavigationArgumentValue>
        ): NavigationArguments? {
            if (values.size > MAX_ARGUMENTS) return null
            if (values.any { (key, value) ->
                    !ARGUMENT_KEY.matches(key) ||
                        FORBIDDEN_ARGUMENT_KEY.matches(key) ||
                        (value is NavigationArgumentValue.Text &&
                            (value.value.length > MAX_ARGUMENT_STRING_LENGTH ||
                                value.value.any { it.isISOControl() }))
                }
            ) return null

            return NavigationArguments(
                Collections.unmodifiableMap(LinkedHashMap(values))
            )
        }
    }
}

data class NavigationAccessRequirement(
    val level: NavigationLevel,
    val authenticationRequired: Boolean = level == NavigationLevel.L2 || level == NavigationLevel.L3,
    val strongAuthenticationRequired: Boolean = level == NavigationLevel.L3
)

data class UniversalNavigationContract(
    val routeId: String,
    val destinationId: String,
    val moduleId: String,
    val destinationType: NavigationDestinationType,
    val navigationLevel: NavigationLevel,
    val arguments: NavigationArguments = NavigationArguments.EMPTY,
    val accessRequirement: NavigationAccessRequirement,
    val returnPolicy: NavigationReturnPolicy,
    val restorationPolicy: NavigationRestorationPolicy,
    val parentRouteId: String? = null,
    val contractVersion: Int = CURRENT_NAVIGATION_CONTRACT_VERSION
)

sealed interface NavigationContractValidation {
    data object Valid : NavigationContractValidation
    data class Invalid(val reasons: List<String>) : NavigationContractValidation
}

/** Structural validation only. A valid contract does not prove route ownership or grant access. */
object UniversalNavigationContractValidator {
    fun validate(contract: UniversalNavigationContract): NavigationContractValidation {
        val errors = mutableListOf<String>()

        if (!IDENTIFIER.matches(contract.routeId)) errors += "INVALID_ROUTE_ID"
        if (!IDENTIFIER.matches(contract.destinationId)) errors += "INVALID_DESTINATION_ID"
        if (!IDENTIFIER.matches(contract.moduleId)) errors += "INVALID_MODULE_ID"
        if (contract.contractVersion != CURRENT_NAVIGATION_CONTRACT_VERSION) {
            errors += "UNSUPPORTED_CONTRACT_VERSION"
        }
        if (contract.accessRequirement.level != contract.navigationLevel) {
            errors += "ACCESS_LEVEL_MISMATCH"
        }

        when (contract.navigationLevel) {
            NavigationLevel.L0, NavigationLevel.L1 -> {
                if (contract.accessRequirement.authenticationRequired ||
                    contract.accessRequirement.strongAuthenticationRequired
                ) {
                    errors += "L0_L1_MUST_NOT_REQUIRE_AUTHENTICATION"
                }
            }
            NavigationLevel.L2 -> {
                if (!contract.accessRequirement.authenticationRequired) {
                    errors += "L2_REQUIRES_AUTHENTICATION"
                }
            }
            NavigationLevel.L3 -> {
                if (!contract.accessRequirement.authenticationRequired) {
                    errors += "L3_REQUIRES_AUTHENTICATION"
                }
                if (!contract.accessRequirement.strongAuthenticationRequired) {
                    errors += "L3_REQUIRES_STRONG_AUTHENTICATION"
                }
            }
        }

        if (contract.destinationType == NavigationDestinationType.GLOBAL &&
            contract.moduleId != "global"
        ) {
            errors += "GLOBAL_DESTINATION_OWNER_MISMATCH"
        }
        if (contract.destinationType != NavigationDestinationType.GLOBAL &&
            !contract.routeId.startsWith("${contract.moduleId}:")
        ) {
            errors += "ROUTE_NOT_OWNED_BY_MODULE"
        }
        if (contract.arguments.asMap().size > MAX_ARGUMENTS) {
            errors += "TOO_MANY_ARGUMENTS"
        }
        when (contract.restorationPolicy) {
            NavigationRestorationPolicy.RESTORE_PARENT -> {
                val parent = contract.parentRouteId
                if (parent == null) {
                    errors += "RESTORE_PARENT_REQUIRES_PARENT_ROUTE"
                } else if (!IDENTIFIER.matches(parent)) {
                    errors += "INVALID_PARENT_ROUTE_ID"
                } else if (parent == contract.routeId) {
                    errors += "PARENT_ROUTE_CANNOT_REFERENCE_SELF"
                }
            }
            NavigationRestorationPolicy.RESTORE_EXACT,
            NavigationRestorationPolicy.RESTORE_SAFE_ROOT,
            NavigationRestorationPolicy.RESTORE_NONE -> {
                if (contract.parentRouteId != null) {
                    errors += "PARENT_ROUTE_ONLY_ALLOWED_FOR_RESTORE_PARENT"
                }
            }
        }

        return if (errors.isEmpty()) NavigationContractValidation.Valid
        else NavigationContractValidation.Invalid(errors)
    }
}
