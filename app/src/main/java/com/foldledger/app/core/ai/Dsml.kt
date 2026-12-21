package com.foldledger.app.core.ai

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Only recover one unambiguous call. Never echo protocol fragments or parse XML entities. */
internal object Dsml {
    private val marker = Regex("""<\s*/?\s*[|｜]\s*DSML""", RegexOption.IGNORE_CASE)
    private val tag = Regex("""<\s*(/?)\s*[|｜]DSML[|｜]\s*""", RegexOption.IGNORE_CASE)
    private val invoke = Regex("""<invoke\s+name=["'](\w+)["']\s*>(.*?)</invoke\s*>""", RegexOption.DOT_MATCHES_ALL)
    private val parameter = Regex("""<parameter\s+name=["'](\w+)["'](?:\s+string=["'](?:true|false)["'])?\s*>(.*?)</parameter\s*>""", RegexOption.DOT_MATCHES_ALL)
    fun contains(text:String) = marker.containsMatchIn(text)
    fun clean(text:String):String {
        val start=marker.find(text)?.range?.first ?: return text.trim()
        return text.take(start).trim().trimEnd('\u0060').trim().ifBlank { "没能读懂模型返回的指令，请再试一次。" }
    }

    fun recover(text:String):JSONObject? {
        if (!contains(text)) return null
        if(text.length>16384) return null
        val normalized=tag.replace(text) { "<"+it.groupValues[1] }
        if (normalized.indexOf("<invoke")!=normalized.lastIndexOf("<invoke")) return null
        val match=invoke.find(normalized) ?: return null
        val args=JSONObject()
        var body=match.groupValues[2].trim()
        while (body.isNotEmpty()) {
            val field=parameter.matchAt(body,0) ?: error("invalid parameter")
            val (name,value)=field.destructured
            val v=value.trim()
            require(!args.has(name) && args.length()<20 && '<' !in v)
            args.put(name,when(name) {
                "entries","terms","excludeKeywords" -> JSONArray(v)
                "undo","settle","remind" -> v.toBooleanStrict()
                else -> v
            })
            body=body.substring(field.range.last+1).trimStart()
        }
        val fn=JSONObject().put("name",match.groupValues[1]).put("arguments",args.toString())
        return JSONObject().put("type","function").put("id","dsml_"+UUID.randomUUID()).put("function",fn)
    }
}
