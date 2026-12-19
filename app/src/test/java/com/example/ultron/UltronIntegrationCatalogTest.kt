package com.example.ultron

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UltronIntegrationCatalogTest {
    @Test
    fun appPackageNamesAreUnique() {
        val packages = UltronIntegrationCatalog.apps.map { it.packageName }
        assertEquals(packages.size, packages.toSet().size)
    }

    @Test
    fun catalogueCoversCoreDesignAndProductivityApps() {
        val names = UltronIntegrationCatalog.apps.map { it.name }.toSet()
        assertTrue("Canva" in names)
        assertTrue("Figma" in names)
        assertTrue("Google Drive" in names)
        assertTrue("Notion" in names)
        assertTrue("GitHub" in names)
    }

    @Test
    fun everyAppHasCategoryAndPackage() {
        assertTrue(UltronIntegrationCatalog.apps.isNotEmpty())
        UltronIntegrationCatalog.apps.forEach { app ->
            assertTrue(app.name.isNotBlank())
            assertTrue(app.category.isNotBlank())
            assertTrue(app.packageName.contains('.'))
        }
    }
}
