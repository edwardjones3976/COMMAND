package com.command

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * An icon button is only an icon, so its icon must say what it does: TalkBack reads a button whose icon has no description as
 * "unlabeled button". And it keeps the default 48 dp touch target: a smaller size set on the button shrinks what a finger can hit,
 * and two small buttons side by side (Edit and Delete) are easy to mistake for each other. This scans the app's own sources.
 */
class IconButtonAccessibilityTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "AGENTS.md").isFile && File(it, "android").isDirectory }

    private val sources: List<File> = File(root, "android/app/src/main/java/com/command").walkTopDown().filter { it.extension == "kt" }.toList()

    private val iconButton = Regex("""(?<!import androidx\.compose\.material3\.)\bIconButton\(""")
    private val iconDescription = Regex("""\bIcon\(.*?contentDescription\s*=\s*([^,)\n]+)""", RegexOption.DOT_MATCHES_ALL)
    private val fixedSize = Regex("""\.size\((\d+)\.dp\)""")

    private class Button(val where: String, val arguments: String, val body: String)

    private val buttons: List<Button> = sources.flatMap { file ->
        val text = file.readText()
        iconButton.findAll(text).map { match ->
            val rest = text.substring(match.range.last + 1)
            val next = iconButton.find(rest)?.range?.first ?: rest.length
            val window = rest.substring(0, minOf(next, WINDOW))
            Button("${file.name}:${text.substring(0, match.range.first).count { it == '\n' } + 1}", window.substringBefore(") {"), window)
        }.toList()
    }

    @Test
    fun `the icon buttons are found`() {
        assertTrue("expected icon buttons in the app's sources, found ${buttons.size}", buttons.size >= 10)
    }

    @Test
    fun `every icon button says what it does`() {
        val unlabeled = buttons.filter { button ->
            if ("semantics" in button.arguments) return@filter false
            val description = iconDescription.find(button.body)?.groupValues?.get(1)?.trim()
            description == null || description == "null"
        }.map { it.where }
        assertTrue("give these icons a contentDescription from string resources:\n${unlabeled.joinToString("\n")}", unlabeled.isEmpty())
    }

    @Test
    fun `no icon button is made smaller than the 48 dp touch target`() {
        val small = buttons.filter { button -> fixedSize.findAll(button.arguments).any { it.groupValues[1].toInt() < 48 } }.map { it.where }
        assertTrue("leave these at the default size:\n${small.joinToString("\n")}", small.isEmpty())
    }

    private companion object {
        /**
         * How far after `IconButton(` its icon is looked for (it stops sooner at the next icon button): enough for a button whose onClick is a
         * few lines long. A longer onClick belongs in a function of its own, as the Voice Debrief's copy does.
         */
        const val WINDOW = 1_200
    }
}
