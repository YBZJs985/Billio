package com.foldledger.app.core.ai

import java.util.ServiceLoader

// The lightweight variant has no provider and cannot load native code.
internal fun runtimeFactory():RuntimeFactory? =
    ServiceLoader.load(RuntimeFactory::class.java, RuntimeFactory::class.java.classLoader).firstOrNull()
