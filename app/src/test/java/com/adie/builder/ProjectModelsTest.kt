package com.adie.builder

import com.adie.builder.model.AppConfig
import com.adie.builder.model.ButtonActionType
import com.adie.builder.model.ComponentKind
import com.adie.builder.model.UiComponentSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectModelsTest {
    @Test
    fun defaultButtonNeverHasEmptyAction() {
        val btn = UiComponentSpec(kind = ComponentKind.BUTTON, label = "Submit")
        assertNotEquals(ButtonActionType.NONE, btn.actionType)
    }

    @Test
    fun defaultConfigValidatesSdkRange() {
        val cfg = AppConfig()
        assertTrue(cfg.minSdk <= cfg.targetSdk)
        assertEquals("com.adie.generated.app", cfg.packageName)
    }
}
