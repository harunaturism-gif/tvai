package pt.aitv

import javax.xml.parsers.DocumentBuilderFactory
import java.io.File

object JvmStrings {
    private val messages by lazy {
        val xml=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/values-pt-rPT/strings.xml"))
        val entries=xml.getElementsByTagName("string")
        (0 until entries.length).associate { index ->
            val node=entries.item(index)
            val key=node.attributes.getNamedItem("name").nodeValue
            R.string::class.java.getField(key).getInt(null) to node.textContent.removeSurrounding("\"").replace("\\n","\n").replace("\\'","'").replace("\\\"","\"")
        }
    }
    fun load(){Language.fixture={messages.getValue(it)}}
}
