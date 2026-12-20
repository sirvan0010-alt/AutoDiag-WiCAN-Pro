package com.autodiag.core.actions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActionRegistryTest {
    @Test
    fun initialCatalogueDoesNotEnableVehicleActuation() {
        val actions = InitialActionCatalogue.registry.all()
        assertTrue(actions.filter { it.risk == ActionRisk.PHYSICAL_MOVEMENT }
            .all { it.availability != ActionAvailability.AVAILABLE })
    }

    @Test
    fun unknownCanCommandIsNotVerified() {
        val action = assertNotNull(
            InitialActionCatalogue.registry.get("can.tesla.rear_trunk.close")
        )
        assertEquals(ActionAvailability.NOT_VERIFIED, action.availability)
        assertEquals(ActionProvider.VERIFIED_WICAN_CAN, action.provider)
    }

    @Test
    fun registryRejectsDuplicateIds() {
        val item = ActionDefinition(
            id = "duplicate",
            title = "Test",
            provider = ActionProvider.LOCAL_ANDROID,
            availability = ActionAvailability.AVAILABLE,
            risk = ActionRisk.READ_ONLY
        )
        assertFailsWith<IllegalArgumentException> { ActionRegistry(listOf(item, item)) }
    }

    @Test
    fun registryReturnsNullForUnknownId() {
        assertNull(InitialActionCatalogue.registry.get("not.registered"))
    }
}
