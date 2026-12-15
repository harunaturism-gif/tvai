package pt.aitv

import okio.BufferedSource
import org.json.*

/** Only return a tool request once every fragment and a completion marker have arrived. */
internal fun readStream(source:BufferedSource,progress:(String)->Unit):JSONObject {
    val reply=StringBuilder()
    val calls=sortedMapOf<Int,JSONObject>()
    var total=0L
    var ended=false
    while(!source.exhausted()) {
        val line=source.readUtf8LineStrict(65536)
        total+=line.length+1
        require(total<1_048_576)
        if(!line.startsWith("data:")) continue
        val data=line.drop(5).trim()
        if(data=="[DONE]") break
        val choice=JSONObject(data).getJSONArray("choices").optJSONObject(0) ?: continue
        val delta=choice.optJSONObject("delta") ?: JSONObject()
        if(!delta.isNull("content")) {
            reply.append(delta.getString("content"))
            if(calls.isEmpty() && reply.length<=2000) progress(reply.toString())
        }
        val chunks=delta.optJSONArray("tool_calls") ?: JSONArray()
        for(i in 0 until chunks.length()) {
            val chunk=chunks.getJSONObject(i)
            val index=chunk.getInt("index")
            require(index in 0..15)
            val call=calls.getOrPut(index){JSONObject().put("type","function").put("function",JSONObject())}
            if(!chunk.isNull("id")) call.put("id",chunk.getString("id"))
            val f=call.getJSONObject("function")
            chunk.optJSONObject("function")?.let { fragment ->
                for(key in listOf("name","arguments")) if(!fragment.isNull(key))
                    f.put(key,f.optString(key,"")+fragment.getString(key))
            }
        }
        if(!choice.isNull("finish_reason")) {
            check(choice.getString("finish_reason") in setOf("stop","tool_calls"))
            ended=true
            break
        }
    }
    check(ended)
    val message=JSONObject().put("role","assistant").put("content",reply.toString())
    if(calls.isNotEmpty()) {
        calls.values.forEach {
            check(it.getString("id").isNotBlank())
            val f=it.getJSONObject("function")
            check(f.getString("name") in operations)
            JSONObject(f.getString("arguments"))
        }
        message.put("tool_calls",JSONArray(calls.values.toList()))
    }
    return message
}
