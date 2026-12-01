package com.yourstudio.shared.core

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSearchTest {
    private val finance = ToolCategory("finance", "Finance")
    private val daily = ToolCategory("daily", "Everyday")
    private fun t(id: String, title: String, cat: ToolCategory = finance, vararg kw: String) =
        ToolDefinition(id, title, "$title description", cat, Icons.Filled.Star, kw.toList())

    private val tools = listOf(
        t("emi", "EMI Calculator", finance, "loan", "home loan", "interest"),
        t("gst", "GST Calculator", finance, "tax", "cgst", "sgst"),
        t("age", "Age Calculator", daily, "birthday", "dob"),
        t("tip", "Tip Calculator", daily, "restaurant", "split"),
    )

    @Test fun keywordFindsTool() = assertEquals(listOf("emi"), ToolSearch.search(tools, "loan").map { it.id })

    @Test fun aliasPrefixFindsTool() = assertEquals(listOf("age"), ToolSearch.search(tools, "birth").map { it.id })

    @Test fun titleRanksFirst() = assertEquals("gst", ToolSearch.search(tools, "gst").first().id)

    @Test fun allWordsMustMatch() = assertTrue(ToolSearch.search(tools, "emi restaurant").isEmpty())

    @Test fun blankQueryReturnsAll() = assertEquals(4, ToolSearch.search(tools, "  ").size)

    @Test fun categoryFilter() = assertEquals(listOf("age", "tip"), ToolSearch.search(tools, "", daily).map { it.id })

    @Test fun caseAndPunctuationIgnored() = assertEquals(listOf("emi"), ToolSearch.search(tools, "HOME-LOAN").map { it.id })

    @Test fun wordOrderBreaksTies() {
        val conv = listOf(t("p2i", "PDF to Image", daily, "pdf to jpg"), t("i2p", "Photo to PDF", daily, "jpg to pdf"))
        assertEquals("i2p", ToolSearch.search(conv, "jpg to pdf").first().id)
        assertEquals("p2i", ToolSearch.search(conv, "pdf to jpg").first().id)
    }
}
