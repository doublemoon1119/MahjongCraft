package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import com.sun.net.httpserver.HttpServer
import org.gradle.testkit.runner.GradleRunner
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** 以本機的伺服器代替 Maven Central，驗證已發布版本的檔案比對。 */
class VerifyReleasedLibrariesTaskTest {
    /** 相同的檔案、還沒發布的版本與開發中的版本通過；POM 的換行不同不算改變；伺服器忙碌時重試。 */
    @Test
    fun `unchanged and unreleased libraries pass`() = withServer { root, server ->
        server.busyAnswers.set(1)
        server.publish("lib/1.0.0/lib-1.0.0.pom", "<project>\n</project>\n")
        server.publish("lib/1.0.0/lib-1.0.0.jar", "classes")
        root.library("lib/1.0.0/lib-1.0.0.pom", "<project>\r\n</project>\r\n")
        root.library("lib/1.0.0/lib-1.0.0.jar", "classes")
        root.library("next/1.1.0/next-1.1.0.jar", "new")
        root.library("next/1.1.0/next-1.1.0.pom", "<project/>")
        root.library("dev/1.1.0-SNAPSHOT/dev-1.1.0-20270101.000000-1.jar", "development")

        val result = run(root, server).build()

        assertContains(result.output, "next 1.1.0 is not released yet")
        assertContains(result.output, "Compared 2 publications at released versions")
        assertEquals(emptyList(), server.requests.filter { "SNAPSHOT" in it })
        assertEquals(listOf("next/1.1.0/next-1.1.0.pom.sha1"), server.requests.filter { "next" in it })
    }

    /** 內容改變，或已發布的版本多出檔案時失敗。 */
    @Test
    fun `a changed library at a released version fails`() = withServer { root, server ->
        server.publish("lib/1.0.0/lib-1.0.0.jar", "classes")
        root.library("lib/1.0.0/lib-1.0.0.jar", "other classes")
        root.library("lib/1.0.0/lib-1.0.0.module", "metadata")

        val result = run(root, server).buildAndFail()

        assertContains(result.output, "lib 1.0.0: [lib-1.0.0.jar, lib-1.0.0.module is not on Maven Central]")
        assertContains(result.output, "Move their version lines to the next -SNAPSHOT")
    }

    /** 伺服器限流時採用鏡像的校驗檔，內容不同仍然失敗。 */
    @Test
    fun `the mirror answers while the server is busy`() = withServer { root, server ->
        ReleasedFiles().use { mirror ->
            server.busyAnswers.set(Int.MAX_VALUE)
            mirror.publish("lib/1.0.0/lib-1.0.0.jar", "classes")
            root.library("lib/1.0.0/lib-1.0.0.jar", "classes")

            val same = run(root, server, mirror).build()
            root.library("lib/1.0.0/lib-1.0.0.jar", "other classes")
            val changed = run(root, server, mirror).buildAndFail()

            assertContains(same.output, "Compared 1 publications at released versions")
            assertContains(changed.output, "lib 1.0.0: [lib-1.0.0.jar]")
        }
    }

    /** 鏡像還沒有剛發布的檔案時，不當成沒有發布，而是再問伺服器；伺服器有回答時不問鏡像。 */
    @Test
    fun `a file missing from the mirror is asked for again`() = withServer { root, server ->
        ReleasedFiles().use { mirror ->
            server.busyAnswers.set(1)
            server.publish("lib/1.0.0/lib-1.0.0.jar", "classes")
            root.library("lib/1.0.0/lib-1.0.0.jar", "other classes")
            root.library("next/1.1.0/next-1.1.0.jar", "new")

            val result = run(root, server, mirror).buildAndFail()

            assertContains(result.output, "lib 1.0.0: [lib-1.0.0.jar]")
            assertContains(result.output, "next 1.1.0 is not released yet")
            assertEquals(listOf("lib/1.0.0/lib-1.0.0.jar.sha1"), mirror.requests)
        }
    }

    /** 寫入一個準備好的檔案。 */
    private fun File.library(path: String, content: String) = resolve("bundle/files/$path").apply { parentFile.mkdirs() }.writeText(content)

    /** 執行比對任務；[mirror] 為 null 時不設定鏡像。 */
    private fun run(root: File, server: ReleasedFiles, mirror: ReleasedFiles? = null): GradleRunner {
        root.resolve("settings.gradle").writeText("")
        root.resolve("build.gradle").writeText(
            """
            plugins { id("mahjongcraft.target-management") }
            tasks.register("verifyReleased", com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.VerifyReleasedLibrariesTask) {
                bundle = layout.projectDirectory.dir("bundle")
                repositoryUrl = "${server.url}"
                ${mirror?.let { "mirrorUrl = \"${it.url}\"" }.orEmpty()}
            }
            """.trimIndent() + "\n",
        )
        return GradleRunner.create().withProjectDir(root).withPluginClasspath().withArguments("verifyReleased")
    }

    /** 建立暫存專案與伺服器。 */
    private fun withServer(block: (File, ReleasedFiles) -> Unit) {
        val root = createTempDirectory("mahjongcraft-released-libraries-test").toFile()
        try {
            ReleasedFiles().use { block(root, it) }
        } finally {
            root.deleteRecursively()
        }
    }

    /** 只提供校驗檔的伺服器。 */
    private class ReleasedFiles : AutoCloseable {
        /** 每個檔案的 SHA-1，key 為校驗檔的路徑。 */
        private val checksums = mutableMapOf<String, String>()

        /** 收到的請求路徑。 */
        val requests: MutableList<String> = mutableListOf()

        /** 接下來要以「請求過多」回應的次數。 */
        val busyAnswers = AtomicInteger()

        /** 處理請求的伺服器。 */
        private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                val path = exchange.requestURI.path.removePrefix("/")
                requests += path
                val body = checksums[path]?.toByteArray()
                when {
                    busyAnswers.getAndUpdate { maxOf(it - 1, 0) } > 0 -> exchange.sendResponseHeaders(429, -1)
                    body == null -> exchange.sendResponseHeaders(404, -1)
                    else -> {
                        exchange.sendResponseHeaders(200, body.size.toLong())
                        exchange.responseBody.write(body)
                    }
                }
                exchange.close()
            }
            start()
        }

        /** 伺服器的網址。 */
        val url: String = "http://${server.address.hostString}:${server.address.port}"

        /** 加入一個已發布的檔案。 */
        fun publish(path: String, content: String) {
            checksums["$path.sha1"] = MessageDigest.getInstance("SHA-1").digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
        }

        /** 停止伺服器。 */
        override fun close() = server.stop(0)
    }
}
