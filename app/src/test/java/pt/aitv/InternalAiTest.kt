package pt.aitv

import kotlin.io.path.createTempDirectory
import java.security.MessageDigest
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class InternalAiTest {
    init { JvmStrings.load() }

    @Test fun unseenPhrases() {
        val samples=mapOf(
            "Tô precisando dar umas boas risadas hoje" to "comedy",
            "Quero ver alguma coisa que me faça rir" to "comedy",
            "Necesito algo para reír" to "comedy",
            "An evening with the kids" to "family",
            "Rire un peu" to "comedy",
            "Ein Film zum Lachen" to "comedy",
            "Есть что нибудь смешное?" to "comedy",
            "Me indica algo que dê medo" to "horror"
        )
        for((text,kind) in samples) assertEquals(text,kind,OfflineIntent.predict(text))
    }
    @Test fun referenceAndFilters() {
        val picks=Picks()
        val first=checkNotNull(OfflineIntent.suggestion("algo para dar boas gargalhadas",ThreadLog(),picks))
        assertTrue("Comédia" in first.item.genres)
        val prior=ThreadLog(title=first.item.title)
        val detail=checkNotNull(OfflineIntent.suggestion("Isso é sobre o que?",prior,picks))
        assertEquals(first.item,detail.item)
        assertTrue(detail.text.contains(first.item.overview))
        val hidden=Picks(taste=Taste().hide(first.item))
        val alternate=OfflineIntent.suggestion("algo para dar boas gargalhadas",prior,hidden)
        assertNotNull(alternate)
        assertNotEquals(first.item,alternate?.item)
    }
    @Test fun abstains() {
        for(text in listOf("Sem terror, por favor","pausa","Desliga daqui a 30 minutos","Abre a Netflix",
                "não quero dar gargalhadas","escreve boa comédia","XYZ 99771","algo com adrenalina e volume 30"))
            assertNull(text,OfflineIntent.suggestion(text,ThreadLog(),Picks()))
    }
    @Test fun verifiedOnly() = runBlocking {
        val folder=createTempDirectory().toFile()
        try {
            val file=folder.resolve("model")
            val payload="abc".toByteArray()
            val hash=QwenFile.hex(MessageDigest.getInstance("SHA-256").apply{update(payload)})
            QwenFile.install(payload.inputStream(),file,3,hash){}
            for(data in listOf("bad","too many","a")) {
                assertTrue(runCatching {QwenFile.install(data.byteInputStream(),file,3,hash){}}.isFailure)
                assertEquals("abc",file.readText())
            }
            assertEquals(1,folder.listFiles()!!.size)
        } finally {folder.deleteRecursively()}
    }
    @Test fun interruptedDownload() = runBlocking {
        val folder=createTempDirectory().toFile()
        try {
            val file=folder.resolve("model")
            val job=launch {
                QwenFile.install(ByteArray(100000).inputStream(),file,100000,""){cancel()}
            }
            job.join()
            assertTrue(job.isCancelled)
            assertTrue(folder.listFiles()!!.isEmpty())
        } finally {folder.deleteRecursively()}
    }
}
