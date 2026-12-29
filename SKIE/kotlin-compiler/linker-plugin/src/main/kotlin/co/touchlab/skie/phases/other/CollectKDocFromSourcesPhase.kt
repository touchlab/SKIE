package co.touchlab.skie.phases.other

import co.touchlab.skie.phases.KotlinIrPhase
import co.touchlab.skie.phases.allModules
import co.touchlab.skie.phases.mainSkieContext
import co.touchlab.skie.phases.moduleFragment
import co.touchlab.skie.shim.IrVisitorVoid
import co.touchlab.skie.shim.visitChildren
import co.touchlab.skie.util.SourceKDocIndex
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.resolve.descriptorUtil.fqNameSafe
import java.io.File

object CollectKDocFromSourcesPhase : KotlinIrPhase {

    context(KotlinIrPhase.Context)
    override suspend fun execute() {
        val kDocMap = mainSkieContext.kDocMap

        val allFiles = (listOf(moduleFragment) + allModules.values)
            .flatMap { it.files }
            .distinctBy { it.fileEntry.name }

        allFiles.forEach { file ->
            collectKDocsFromFile(file, kDocMap)
        }
    }

    private fun collectKDocsFromFile(file: IrFile, kDocMap: MutableMap<String, String>) {
        val sourceFile = File(file.fileEntry.name)
        if (!sourceFile.exists()) return

        val kDocIndex = SourceKDocIndex(sourceFile.readText())

        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                visitChildren(element)
            }

            override fun visitClass(declaration: IrClass) {
                kDocIndex.extractSwiftDocBefore(declaration.startOffset)?.let { swiftDoc ->
                    kDocMap[declaration.descriptor.fqNameSafe.asString()] = swiftDoc
                }
                visitChildren(declaration)
            }

            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                kDocIndex.extractSwiftDocBefore(declaration.startOffset)?.let { swiftDoc ->
                    kDocMap[declaration.descriptor.fqNameSafe.asString()] = swiftDoc
                }
            }

            override fun visitProperty(declaration: IrProperty) {
                kDocIndex.extractSwiftDocBefore(declaration.startOffset)?.let { swiftDoc ->
                    kDocMap[declaration.descriptor.fqNameSafe.asString()] = swiftDoc
                }
            }

            override fun visitConstructor(declaration: IrConstructor) {
                kDocIndex.extractSwiftDocBefore(declaration.startOffset)?.let { swiftDoc ->
                    kDocMap[declaration.descriptor.fqNameSafe.asString()] = swiftDoc
                }
            }

            override fun visitEnumEntry(declaration: IrEnumEntry) {
                kDocIndex.extractSwiftDocBefore(declaration.startOffset)?.let { swiftDoc ->
                    kDocMap[declaration.descriptor.fqNameSafe.asString()] = swiftDoc
                }
            }
        }
        visitor.visitChildren(file)
    }
}
