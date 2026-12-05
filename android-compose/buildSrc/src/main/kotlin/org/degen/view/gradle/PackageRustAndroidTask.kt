package org.degen.view.gradle

import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

abstract class PackageRustAndroidTask : DefaultTask() {
    @get:Internal
    abstract val rustProjectDirectory: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val kotlinSourcesDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val jniLibrariesDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val includeDirectory: DirectoryProperty

    @get:Inject
    abstract val execOperations: ExecOperations

    @TaskAction
    fun packageAndroid() {
        execOperations.exec {
            workingDir(rustProjectDirectory.get().asFile)
            commandLine("boltffi", "pack", "android")
        }
    }
}
