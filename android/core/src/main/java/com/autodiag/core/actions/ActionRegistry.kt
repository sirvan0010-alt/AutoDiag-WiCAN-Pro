package com.autodiag.core.actions

/** Provider selection is explicit; there is no silent fallback between providers. */
enum class ActionProvider {
    TESLA_FLEET_API,
    VERIFIED_WICAN_CAN,
    LOCAL_ANDROID,
    MQTT_HOME_ASSISTANT,
    UNSUPPORTED
}

enum class ActionAvailability {
    AVAILABLE,
    REQUIRES_AUTHORIZATION,
    REQUIRES_DEVICE,
    NOT_VERIFIED,
    NOT_SUPPORTED
}

enum class ActionRisk {
    READ_ONLY,
    REVERSIBLE_COMFORT,
    VEHICLE_ACCESS,
    PHYSICAL_MOVEMENT,
    EXCLUDED
}

sealed interface ActionParameter {
    val key: String
    val required: Boolean

    data class BooleanValue(
        override val key: String,
        override val required: Boolean = true
    ) : ActionParameter

    data class IntegerRange(
        override val key: String,
        val minimum: Int,
        val maximum: Int,
        val allowedValues: Set<Int> = emptySet(),
        override val required: Boolean = true
    ) : ActionParameter {
        init {
            require(minimum <= maximum) { "minimum must not exceed maximum" }
            require(allowedValues.all { it in minimum..maximum }) {
                "allowedValues must stay inside the declared range"
            }
        }

        fun accepts(value: Int): Boolean =
            value in minimum..maximum && (allowedValues.isEmpty() || value in allowedValues)
    }

    data class EnumValue(
        override val key: String,
        val allowedValues: Set<String>,
        override val required: Boolean = true
    ) : ActionParameter {
        init { require(allowedValues.isNotEmpty()) { "enum requires at least one value" } }
        fun accepts(value: String): Boolean = value in allowedValues
    }
}

data class ActionDefinition(
    val id: String,
    val title: String,
    val provider: ActionProvider,
    val availability: ActionAvailability,
    val risk: ActionRisk,
    val parameters: List<ActionParameter> = emptyList(),
    val requiresFreshVehicleState: Boolean = false,
    val requiresExplicitConfirmation: Boolean = false,
    val requiredPreconditions: Map<String, ActionValue> = emptyMap(),
    val unavailableReason: String? = null
) {
    init {
        require(id.isNotBlank()) { "action id is required" }
        require(title.isNotBlank()) { "action title is required" }
        require(!requiresFreshVehicleState || requiredPreconditions.isNotEmpty()) {
            "fresh-state actions must declare typed required preconditions"
        }
        require(parameters.map { it.key }.distinct().size == parameters.size) {
            "parameter keys must be unique"
        }
        require(
            availability != ActionAvailability.NOT_SUPPORTED ||
                provider == ActionProvider.UNSUPPORTED
        ) { "NOT_SUPPORTED actions must use UNSUPPORTED provider" }
        require(
            availability != ActionAvailability.NOT_VERIFIED ||
                provider == ActionProvider.VERIFIED_WICAN_CAN
        ) { "NOT_VERIFIED is reserved for unverified CAN capabilities" }
    }
}

class ActionRegistry(definitions: Collection<ActionDefinition>) {
    private val byId = definitions.associateBy { it.id }

    init {
        require(byId.size == definitions.size) { "action IDs must be unique" }
    }

    fun get(id: String): ActionDefinition? = byId[id]
    fun all(): List<ActionDefinition> = byId.values.sortedBy { it.id }
}

/** Initial catalogue intentionally contains no enabled vehicle-actuation action. */
object InitialActionCatalogue {
    val registry = ActionRegistry(
        listOf(
            ActionDefinition(
                id = "local.capture.start",
                title = "Start passive capture",
                provider = ActionProvider.LOCAL_ANDROID,
                availability = ActionAvailability.AVAILABLE,
                risk = ActionRisk.READ_ONLY
            ),
            ActionDefinition(
                id = "local.report.create",
                title = "Create diagnostic report",
                provider = ActionProvider.LOCAL_ANDROID,
                availability = ActionAvailability.AVAILABLE,
                risk = ActionRisk.READ_ONLY
            ),
            ActionDefinition(
                id = "home.scene.activate",
                title = "Activate home scene",
                provider = ActionProvider.MQTT_HOME_ASSISTANT,
                availability = ActionAvailability.REQUIRES_DEVICE,
                risk = ActionRisk.REVERSIBLE_COMFORT
            ),
            ActionDefinition(
                id = "tesla.trunk.rear.close",
                title = "Close rear trunk",
                provider = ActionProvider.TESLA_FLEET_API,
                availability = ActionAvailability.REQUIRES_AUTHORIZATION,
                risk = ActionRisk.PHYSICAL_MOVEMENT,
                requiresFreshVehicleState = true,
                requiresExplicitConfirmation = true,
                requiredPreconditions = mapOf(
                    "vehicle.gear" to ActionValue.EnumValue("PARK"),
                    "vehicle.trunk.rear" to ActionValue.EnumValue("OPEN")
                ),
                unavailableReason = "Fleet API authorization, exact command semantics and read-back are not yet integrated."
            ),
            ActionDefinition(
                id = "can.tesla.rear_trunk.close",
                title = "Close rear trunk over CAN",
                provider = ActionProvider.VERIFIED_WICAN_CAN,
                availability = ActionAvailability.NOT_VERIFIED,
                risk = ActionRisk.PHYSICAL_MOVEMENT,
                requiresFreshVehicleState = true,
                requiresExplicitConfirmation = true,
                requiredPreconditions = mapOf(
                    "vehicle.gear" to ActionValue.EnumValue("PARK"),
                    "vehicle.trunk.rear" to ActionValue.EnumValue("OPEN")
                ),
                unavailableReason = "No command is approved for the exact vehicle software and bus."
            )
        )
    )
}
