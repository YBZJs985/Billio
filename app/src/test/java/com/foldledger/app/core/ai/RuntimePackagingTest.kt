package com.foldledger.app.core.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimePackagingTest {
    @Test fun providerMatchesDependencyWithoutLoadingJni() {
        val loader = RuntimeFactory::class.java.classLoader
        val hasRuntime = try {
            Class.forName("com.google.ai.edge.litertlm.Engine", false, loader)
            true
        } catch (_: ClassNotFoundException) {
            false
        }
        val provider = runtimeFactory()
        assertEquals(hasRuntime, provider != null)
        if (hasRuntime) assertEquals("LiteRtFactory", provider?.javaClass?.simpleName)
    }
}
