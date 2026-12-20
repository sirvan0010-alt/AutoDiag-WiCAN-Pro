package com.autodiag.core.buttons

import com.autodiag.core.actions.ActionAvailability
import com.autodiag.core.actions.ActionRegistry

data class ButtonProfileValidation(
    val valid: Boolean,
    val unknownActionIds: List<String> = emptyList(),
    val unavailableActionIds: List<String> = emptyList()
)

/** Prevents profiles from mapping gestures to arbitrary strings or disabled capabilities. */
object ButtonProfileValidator {
    fun validate(
        profile: ProgrammableButtonProfile,
        registry: ActionRegistry
    ): ButtonProfileValidation {
        val actions = profile.mappings.values.distinct().mapNotNull { id ->
            registry.get(id)?.let { id to it }
        }.toMap()
        val unknown = profile.mappings.values.distinct().filter { registry.get(it) == null }
        val unavailable = actions.filterValues {
            it.availability == ActionAvailability.NOT_SUPPORTED ||
                it.availability == ActionAvailability.NOT_VERIFIED
        }.keys.toList()

        return ButtonProfileValidation(
            valid = unknown.isEmpty() && unavailable.isEmpty(),
            unknownActionIds = unknown,
            unavailableActionIds = unavailable
        )
    }
}
