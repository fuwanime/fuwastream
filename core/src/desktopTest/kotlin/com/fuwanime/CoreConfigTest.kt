package com.fuwanime

import com.fuwanime.data.core.CoreConfig
import com.fuwanime.data.core.CoreConfigHolder
import org.junit.Assert.assertEquals
import org.junit.Test

class CoreConfigTest {
    @Test fun holderIsSetBeforeUse() {
        val config = CoreConfig("ua", "fuwanime/fuwastream", debug = false, versionName = "3.7.2", versionCode = 43007002, updaterEnabled = true)
        CoreConfigHolder.config = config
        assertEquals(config, CoreConfigHolder.config)
    }
}
