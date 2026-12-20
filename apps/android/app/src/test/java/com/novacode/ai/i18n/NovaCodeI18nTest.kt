package com.novacode.ai.i18n

import com.termux.terminal.NovaCodeLang
import com.novacode.ai.session.Metric
import com.novacode.ai.session.SessionRecord
import com.novacode.ai.session.SessionTitlePolicy
import com.novacode.ai.ui.ProcessCategory
import com.novacode.ai.ui.dashboardMetric
import com.novacode.ai.ui.dashboardMetrics
import com.novacode.ai.ui.reasoningCaption
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class NovaCodeI18nTest {
    private lateinit var savedLocale: Locale
    private var savedProp: String? = null

    @Before
    fun setUp() {
        savedLocale = Locale.getDefault()
        savedProp = System.getProperty("novacode.lang")
        System.clearProperty("novacode.lang")
        NovaCodeI18n.resetForTest()
        NovaCodeLang.setOverride(null)
    }

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
        if (savedProp == null) {
            System.clearProperty("novacode.lang")
        } else {
            System.setProperty("novacode.lang", savedProp!!)
        }
        NovaCodeI18n.resetForTest()
        NovaCodeLang.setOverride(null)
    }

    @Test
    fun switchesBySystemLocaleBetweenChineseAndEnglish() {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        NovaCodeI18n.resetForTest()
        assertTrue(NovaCodeI18n.isZh())
        assertEquals("zh", NovaCodeI18n.langCode())
        assertEquals("设置", tr("设置", "Settings"))
        assertTrue(NovaCodeLang.isZh())
        assertEquals("zh", NovaCodeLang.code())

        Locale.setDefault(Locale.TRADITIONAL_CHINESE)
        NovaCodeI18n.resetForTest()
        assertTrue(NovaCodeI18n.isZh())
        assertEquals("zh", NovaCodeI18n.langCode())

        Locale.setDefault(Locale.US)
        NovaCodeI18n.resetForTest()
        NovaCodeLang.setOverride("en")
        assertFalse(NovaCodeI18n.isZh())
        assertEquals("en", NovaCodeI18n.langCode())
        assertEquals("Settings", tr("设置", "Settings"))
        assertFalse(NovaCodeLang.isZh())
        assertEquals("en", NovaCodeLang.code())

        Locale.setDefault(Locale.JAPAN)
        NovaCodeI18n.resetForTest()
        assertFalse(NovaCodeI18n.isZh())
        assertEquals("en", NovaCodeI18n.langCode())
    }

    @Test
    fun dashboardMetricsNormalizeBilingualLabels() {
        val raw = listOf(
            Metric("Context", "12500 / 200000 · 6.3%"),
            Metric("累计 · 输入缓存命中", "8000 / 10000 · 80%"),
            Metric("CLI recorded cost · USD", "$0.042"),
            Metric("Account balance · OpenAI", "$18.50"),
        )

        Locale.setDefault(Locale.US)
        NovaCodeI18n.resetForTest()
        val enResult = dashboardMetrics(raw)
        assertEquals(
            listOf("Context", "Cache hit", "Cost", "Account balance · OpenAI"),
            enResult.map { it.label },
        )
        assertEquals("$0.042", dashboardMetric(Metric("CLI 累计估算 · USD", "$0.042")).value)

        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        NovaCodeI18n.resetForTest()
        val zhResult = dashboardMetrics(raw)
        assertEquals(
            listOf("上下文", "缓存命中", "费用", "账户余额 · OpenAI"),
            zhResult.map { it.label },
        )
    }

    @Test
    fun sessionTitleAndProcessLabelsFollowActiveLocale() {
        Locale.setDefault(Locale.US)
        NovaCodeI18n.resetForTest()
        assertEquals("Untitled session", SessionTitlePolicy.unnamed)
        assertTrue(SessionTitlePolicy.isUnnamed("未命名会话"))
        assertTrue(SessionTitlePolicy.isUnnamed("Untitled session"))
        assertEquals("Thinking", reasoningCaption("running"))
        assertEquals("Terminal", ProcessCategory.Terminal.caption)

        val record = SessionRecord(id = "s1", title = "未命名会话", environment = "noroot", cwd = "/tmp")
        SessionTitlePolicy.refresh(record)
        assertEquals("Untitled session", record.title)

        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        NovaCodeI18n.resetForTest()
        SessionTitlePolicy.refresh(record)
        assertEquals("未命名会话", record.title)
        assertEquals("思考中", reasoningCaption("running"))
        assertEquals("终端", ProcessCategory.Terminal.caption)
    }

    @Test
    fun overrideLanguageAndSystemPropertyTakePrecedenceOverConfigurationAndDefault() {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        NovaCodeI18n.resetForTest()
        NovaCodeI18n.onConfigurationChanged(null)
        assertTrue(NovaCodeI18n.isZh())

        NovaCodeI18n.updateConfiguredLanguage("en")
        assertFalse(NovaCodeI18n.isZh())
        assertEquals("en", NovaCodeI18n.langCode())

        System.setProperty("novacode.lang", "zh-TW")
        assertTrue(NovaCodeI18n.isZh())
        assertEquals("zh", NovaCodeI18n.langCode())

        NovaCodeI18n.overrideLanguage = "en-US"
        assertFalse(NovaCodeI18n.isZh())
        assertEquals("en", NovaCodeI18n.langCode())

        NovaCodeI18n.overrideLanguage = "  "
        assertTrue(NovaCodeI18n.isZh())

        System.clearProperty("novacode.lang")
        assertFalse(NovaCodeI18n.isZh())

        NovaCodeI18n.updateConfiguredLanguage(null)
        assertTrue(NovaCodeI18n.isZh())
    }
}
