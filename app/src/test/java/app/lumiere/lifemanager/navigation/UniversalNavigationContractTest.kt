package app.lumiere.lifemanager.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalNavigationContractTest {
    private fun validContract(
        level: NavigationLevel = NavigationLevel.L1,
        type: NavigationDestinationType = NavigationDestinationType.MODULE,
        moduleId: String = "tasks",
        routeId: String = "tasks:collection",
        access: NavigationAccessRequirement = NavigationAccessRequirement(level)
    ) = UniversalNavigationContract(
        routeId = routeId,
        destinationId = "tasks.collection",
        moduleId = moduleId,
        destinationType = type,
        navigationLevel = level,
        arguments = NavigationArguments.EMPTY,
        accessRequirement = access,
        returnPolicy = NavigationReturnPolicy.KEEP_ORIGIN,
        restorationPolicy = NavigationRestorationPolicy.RESTORE_EXACT
    )

    @Test
    fun validModuleContractIsAccepted() {
        assertEquals(
            NavigationContractValidation.Valid,
            UniversalNavigationContractValidator.validate(validContract())
        )
    }

    @Test
    fun restoreParentRequiresAValidParentRouteId() {
        val missing = validContract().copy(
            restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT
        )
        val missingResult = UniversalNavigationContractValidator.validate(missing)
        assertTrue(missingResult is NavigationContractValidation.Invalid)
        assertTrue((missingResult as NavigationContractValidation.Invalid).reasons
            .contains("RESTORE_PARENT_REQUIRES_PARENT_ROUTE"))

        val valid = missing.copy(parentRouteId = "global:home")
        assertEquals(NavigationContractValidation.Valid,
            UniversalNavigationContractValidator.validate(valid))
    }

    @Test
    fun parentRouteIsRejectedForPoliciesOtherThanRestoreParent() {
        val contract = validContract().copy(parentRouteId = "global:home")
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid).reasons
            .contains("PARENT_ROUTE_ONLY_ALLOWED_FOR_RESTORE_PARENT"))
    }

    @Test
    fun globalDestinationMustUseGlobalOwner() {
        val contract = validContract(
            type = NavigationDestinationType.GLOBAL,
            moduleId = "tasks",
            routeId = "global:home"
        )
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid)
            .reasons.contains("GLOBAL_DESTINATION_OWNER_MISMATCH"))
    }

    @Test
    fun moduleCannotDeclareRouteOutsideItsNamespace() {
        val contract = validContract(routeId = "finance:detail")
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid)
            .reasons.contains("ROUTE_NOT_OWNED_BY_MODULE"))
    }

    @Test
    fun l3RequiresStrongAuthentication() {
        val contract = validContract(
            level = NavigationLevel.L3,
            access = NavigationAccessRequirement(
                level = NavigationLevel.L3,
                authenticationRequired = true,
                strongAuthenticationRequired = false
            )
        )
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid)
            .reasons.contains("L3_REQUIRES_STRONG_AUTHENTICATION"))
    }

    @Test
    fun l2CannotDisableAuthentication() {
        val contract = validContract(
            level = NavigationLevel.L2,
            access = NavigationAccessRequirement(
                level = NavigationLevel.L2,
                authenticationRequired = false,
                strongAuthenticationRequired = false
            )
        )
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid)
            .reasons.contains("L2_REQUIRES_AUTHENTICATION"))
    }

    @Test
    fun l3CannotDisableAuthentication() {
        val contract = validContract(
            level = NavigationLevel.L3,
            access = NavigationAccessRequirement(
                level = NavigationLevel.L3,
                authenticationRequired = false,
                strongAuthenticationRequired = true
            )
        )
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid)
            .reasons.contains("L3_REQUIRES_AUTHENTICATION"))
    }

    @Test
    fun l0AndL1CannotRequireAuthenticationInContract() {
        listOf(NavigationLevel.L0, NavigationLevel.L1).forEach { level ->
            val contract = validContract(
                level = level,
                access = NavigationAccessRequirement(
                    level = level,
                    authenticationRequired = true,
                    strongAuthenticationRequired = false
                )
            )
            val result = UniversalNavigationContractValidator.validate(contract)
            assertTrue(result is NavigationContractValidation.Invalid)
            assertTrue((result as NavigationContractValidation.Invalid)
                .reasons.contains("L0_L1_MUST_NOT_REQUIRE_AUTHENTICATION"))
        }
    }

    @Test
    fun accessLevelMustMatchNavigationLevel() {
        val contract = validContract(
            level = NavigationLevel.L2,
            access = NavigationAccessRequirement(NavigationLevel.L1)
        )
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid)
            .reasons.contains("ACCESS_LEVEL_MISMATCH"))
    }

    @Test
    fun unsupportedContractVersionIsRejected() {
        val contract = validContract().copy(contractVersion = 99)
        val result = UniversalNavigationContractValidator.validate(contract)
        assertTrue(result is NavigationContractValidation.Invalid)
        assertTrue((result as NavigationContractValidation.Invalid)
            .reasons.contains("UNSUPPORTED_CONTRACT_VERSION"))
    }

    @Test
    fun argumentsAreCopiedAndExposedAsImmutableMap() {
        val source = linkedMapOf<String, NavigationArgumentValue>(
            "itemId" to NavigationArgumentValue.Text("task-42")
        )
        val arguments = NavigationArguments.create(source)
        assertTrue(arguments != null)
        source["itemId"] = NavigationArgumentValue.Text("changed")
        assertEquals(
            NavigationArgumentValue.Text("task-42"),
            arguments?.get("itemId")
        )
        assertFalse(arguments?.asMap() === source)
    }

    @Test
    fun sensitiveArgumentNamesAreRejected() {
        val arguments = NavigationArguments.create(
            mapOf("accessToken" to NavigationArgumentValue.Text("not-allowed"))
        )
        assertEquals(null, arguments)
    }

    @Test
    fun oversizedArgumentCollectionsAreRejected() {
        val values = (1..17).associate { "arg$it" to NavigationArgumentValue.Integer(it) }
        assertEquals(null, NavigationArguments.create(values))
    }

    @Test
    fun controlCharactersInTextArgumentsAreRejected() {
        assertEquals(
            null,
            NavigationArguments.create(
                mapOf("itemId" to NavigationArgumentValue.Text("task\u0000-42"))
            )
        )
    }
}
