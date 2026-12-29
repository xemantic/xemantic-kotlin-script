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

package com.xemantic.kotlin.script.test

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageLocation
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import java.io.File
import kotlin.io.path.createTempDirectory

/** A compiler plugin rejecting every function named `forbidden`, the way plugins report, by the message collector of the compiler. */
@OptIn(ExperimentalCompilerApi::class)
class ForbiddingPluginRegistrar : CompilerPluginRegistrar() {

    override val pluginId: String = "com.xemantic.kotlin.script.test.forbidding"

    override val supportsK2: Boolean = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        @OptIn(MessageCollectorAccess::class)
        val messageCollector = configuration.messageCollector
        IrGenerationExtension.registerExtension(ForbiddingExtension(messageCollector))
    }

}

private class ForbiddingExtension(private val messageCollector: MessageCollector) : IrGenerationExtension {

    override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
        moduleFragment.files.forEach { file ->
            file.acceptChildrenVoid(ForbiddingVisitor(file))
        }
    }

    private inner class ForbiddingVisitor(private val file: IrFile) : IrVisitorVoid() {

        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        override fun visitSimpleFunction(declaration: IrSimpleFunction) {
            if (declaration.name.asString() == "forbidden") {
                val entry = file.fileEntry
                messageCollector.report(
                    CompilerMessageSeverity.ERROR, "The plugin forbids it",
                    CompilerMessageLocation.create(
                        entry.name, entry.getLineNumber(declaration.startOffset) + 1, entry.getColumnNumber(declaration.startOffset) + 1, null
                    )
                )
            }
            super.visitSimpleFunction(declaration)
        }

    }

}

/**
 * A directory to give as the [ForbiddingPluginRegistrar]: it has only the service entry, as the class is the one of the tests,
 * whose resources must not have it, for the compiler not to find it unless it is given.
 */
fun forbiddingPlugin(): File = createTempDirectory("forbidding-plugin").toFile().also {
    it.resolve("META-INF/services").apply { mkdirs() }
        .resolve("org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar")
        .writeText(ForbiddingPluginRegistrar::class.java.name)
}

@RequiresOptIn
annotation class Risky

@Risky
fun risky(): Int = 42
