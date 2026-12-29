/*
 * xemantic-kotlin-script - Kotlin script execution with LLM-friendly diagnostics
 * Copyright (C) 2026  Kazimierz Pogoda / Xemantic
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.xemantic.kotlin.script

import com.xemantic.kotlin.script.test.forbiddingPlugin
import com.xemantic.kotlin.test.assert
import com.xemantic.kotlin.test.be
import com.xemantic.kotlin.test.have
import com.xemantic.kotlin.test.should
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith

class CompilerPluginsTest {

    private val plugin = forbiddingPlugin()

    @AfterTest
    fun cleanUp() {
        plugin.deleteRecursively()
    }

    @Test
    fun `should report error of compiler plugin with its line`() = runTest {
        ScriptSession(compilerPlugins = listOf(plugin)).use { session ->
            // when
            val result = session.execute("val x = 1\nfun forbidden() = 2")

            // then
            result should {
                be<ScriptResult.Error>()
                have(phase == ExecutionPhase.COMPILATION)
                have("The plugin forbids it" in message)
                have("fun forbidden() = 2" in message)
            }
        }
    }

    @Test
    fun `should leave nothing of snippet rejected by compiler plugin`() = runTest {
        ScriptSession(compilerPlugins = listOf(plugin)).use { session ->
            // given
            session.execute("val log = mutableListOf(\"first\")\nval size = 1")
            session.execute("log += \"rejected\"\nval size = \"redeclared\"\nval own = 3\nfun forbidden() = 2")

            // when
            val log = session.execute("log.toList()")
            val size = session.execute("size + 1")
            val own = session.execute("own")

            // then
            assert((log as ScriptResult.Value).value == listOf("first"))
            assert((size as ScriptResult.Value).value == 2)
            own should {
                be<ScriptResult.Error>()
                have("own" in message)
            }
        }
    }

    @Test
    fun `should go on after the very first snippet was rejected by compiler plugin`() = runTest {
        ScriptSession(compilerPlugins = listOf(plugin)).use { session ->
            // given
            session.execute("fun forbidden() = 2")

            // when
            val result = session.execute("1 + 1")

            // then
            assert((result as ScriptResult.Value).value == 2)
        }
    }

    @Test
    fun `should not apply compiler plugin which was not given`() = runTest {
        ScriptSession().use { session ->
            // when
            val result = session.execute("fun forbidden() = 2\nforbidden()")

            // then
            assert((result as ScriptResult.Value).value == 2)
        }
    }

    @Test
    fun `should keep own compiler plugins next to the given ones`() = runTest {
        ScriptSession(compilerPlugins = listOf(plugin)).use { session ->
            // when
            val result = session.execute(
                """
                import kotlinx.serialization.Serializable
                import kotlinx.serialization.json.Json
                @Serializable data class Point(val x: Int)
                delay(1)
                Json.encodeToString(Point(1))
                """.trimIndent()
            )

            // then
            assert((result as ScriptResult.Value).value == "{\"x\":1}")
        }
    }

    @Test
    fun `should compile snippets with the given compiler options`() = runTest {
        // given
        val snippet = "com.xemantic.kotlin.script.test.risky()"

        // when
        val without = ScriptSession().use { it.execute(snippet) }
        val with = ScriptSession(
            compilerOptions = listOf("-opt-in=com.xemantic.kotlin.script.test.Risky")
        ).use { it.execute(snippet) }

        // then
        assert(without is ScriptResult.Error)
        assert((with as ScriptResult.Value).value == 42)
    }

    @Test
    fun `should reject missing compiler plugin and one given as option`() {
        // when
        val missing = assertFailsWith<IllegalArgumentException> {
            ScriptSession(compilerPlugins = listOf(File("missing.jar")))
        }
        val option = assertFailsWith<IllegalArgumentException> {
            ScriptSession(compilerOptions = listOf("-Xplugin=a.jar"))
        }

        // then
        assert(missing.message == "No such compiler plugin: missing.jar")
        assert(option.message == "Give a compiler plugin by compilerPlugins instead of: -Xplugin=a.jar")
    }

}
