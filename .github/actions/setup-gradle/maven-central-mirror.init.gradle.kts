// Downloads what a build would take from Maven Central from Google's mirror of it first.
//
// Maven Central rate-limits busy CI runners, and GitHub-hosted runners share their addresses with other jobs.
// In every repository list that holds Maven Central or the Gradle Plugin Portal, which forwards what it does not host
// to Maven Central:
// - the mirror takes the place of the first of them, so repositories ahead of it, such as Loom's Mojang repository,
//   keep their priority;
// - the Plugin Portal and then Maven Central move to the end, so a module that only another repository has, such as a
//   Fabric plugin, is found there before a request can reach Maven Central.
// A module the mirror does not have yet, such as a release from the last day, is looked up in the later repositories,
// with Maven Central itself as the last fallback.
// Lists without either repository stay untouched, so a project without repositories of its own keeps using the
// repositories declared in the settings.

import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository

val mavenCentralUrl = Regex("^https://(repo\\.maven\\.apache\\.org|repo1\\.maven\\.org)/maven2/?$")
val pluginPortalUrl = Regex("^https://plugins\\.gradle\\.org/m2/?$")
val mirrorName = "mavenCentralMirror"
val mirrorUrl = "https://maven-central.storage-download.googleapis.com/maven2/"

fun ArtifactRepository.matches(pattern: Regex): Boolean =
    this is MavenArtifactRepository && pattern.matches(url.toString())

fun ArtifactRepository.isMovedToEnd(): Boolean = matches(pluginPortalUrl) || matches(mavenCentralUrl)

fun RepositoryHandler.arrangeAroundMirror() {
    val firstMovedToEnd = indexOfFirst { it.isMovedToEnd() }
    if (firstMovedToEnd < 0) return
    val existingMirror = firstOrNull { it.name == mirrorName }
    if (existingMirror == null) {
        val mirror = maven {
            name = mirrorName
            url = java.net.URI(mirrorUrl)
        }
        remove(mirror)
        add(firstMovedToEnd, mirror)
    } else if (indexOf(existingMirror) > firstMovedToEnd) {
        remove(existingMirror)
        add(firstMovedToEnd, existingMirror)
    }
    val movedToEnd = filter { it.matches(pluginPortalUrl) } + filter { it.matches(mavenCentralUrl) }
    if (takeLast(movedToEnd.size) != movedToEnd) {
        movedToEnd.forEach { repository ->
            remove(repository)
            add(repository)
        }
    }
}

fun RepositoryHandler.preferMirror() {
    // Adding and moving repositories notifies this callback again; those notifications are the script's own.
    var arranging = false
    all {
        if (arranging) return@all
        arranging = true
        try {
            arrangeAroundMirror()
        } finally {
            arranging = false
        }
    }
}

beforeSettings {
    buildscript.repositories.preferMirror()
    pluginManagement.repositories.preferMirror()
    dependencyResolutionManagement.repositories.preferMirror()
}

allprojects {
    buildscript.repositories.preferMirror()
    repositories.preferMirror()
}
