package com.foldledger.app.core.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.net.URI
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal const val DEEPSEEK = "https://api.deepseek.com/v1"
internal const val FAST_MODEL = "deepseek-chat"

internal data class AiConfig(val base: String=DEEPSEEK, val key: String="", val model: String=FAST_MODEL,
    val auto: Boolean=false, val custom: Boolean=false, val disableThinking:Boolean=base.trimEnd('/')==DEEPSEEK,
    val providerPreset:ProviderPreset=if(custom) ProviderPreset.CUSTOM else ProviderPreset.DEEPSEEK,
    val profileId:String?=null) {
    override fun toString() = "AiConfig(redacted)"
    fun validate() {
        if (key.isBlank()) throw Clarify("请先填写 API Key。")
        if (!key.matches(Regex("[!-~]{1,512}"))) throw Clarify("API Key 含空格或无效字符。")
        if (!model.matches(Regex("[a-zA-Z0-9._:/@+-]{1,160}"))) throw Clarify("请核对模型名称。")
        val uri=runCatching { URI(base) }.getOrNull()
        if (uri==null || uri.scheme!="https" || uri.host.isNullOrBlank() || uri.userInfo!=null ||
            uri.rawQuery!=null || uri.fragment!=null || uri.port !in -1..65535 || base.length>512 ||
            uri.path.endsWith("/chat/completions")) throw Clarify("请填写 HTTPS Base URL，不带参数或 /chat/completions。")
    }
}

internal enum class ProviderPreset(val title:String,val url:String,val model:String) {
    DEEPSEEK("DeepSeek","https://api.deepseek.com","deepseek-flash"),
    ZHIPU("智谱 GLM","https://open.bigmodel.cn/api/paas/v4","GLM-4.7-Flash"),
    QWEN_DASHSCOPE("阿里百炼","https://dashscope.aliyuncs.com/compatible-mode/v1","qwen-flash"),
    CUSTOM("自定义","","")
}

internal data class CloudModelProfile(
    val id:String=java.util.UUID.randomUUID().toString(),
    val displayName:String="",
    val providerPreset:ProviderPreset=ProviderPreset.DEEPSEEK,
    val baseUrl:String=providerPreset.url,
    val modelName:String=providerPreset.model,
    val disableThinking:Boolean=true,
    val updatedAt:Long=0
) {
    val host get()=URI(baseUrl).host
    fun config(key:String,auto:Boolean)=AiConfig(baseUrl,key,modelName,auto,providerPreset!=ProviderPreset.DEEPSEEK,
        disableThinking,providerPreset,id)
}
internal data class ProfileList(val rows:List<CloudModelProfile> = emptyList(),val activeProfileId:String?=null,
    val auto:Boolean=false) {
    val active get()=rows.find { it.id==activeProfileId }
}

/** Outer envelope remains compatible with the old Keystore alias. Each credential
 * has its own random IV, with the profile ID authenticated as associated data. */
internal class AiVault(context: Context,private val testSecret:(()->SecretKey)?=null) {
    private val file=AtomicFile(File(context.noBackupFilesDir,"billio-ai.bin"))
    private val alias="billio.ai.config.v1"
    private fun secret(): SecretKey {
        testSecret?.let { return it() }
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
    private data class Book(val list:ProfileList,val keys:Map<String,String>)
    private fun seal(data:String,id:String?=null):ByteArray {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,secret())
        if(id!=null) cipher.updateAAD(id.toByteArray())
        return cipher.iv+cipher.doFinal(data.toByteArray())
    }
    private fun open(data:ByteArray,id:String?=null):String {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,secret(),GCMParameterSpec(128,data.copyOfRange(0,12)))
        if(id!=null) cipher.updateAAD(id.toByteArray())
        return String(cipher.doFinal(data,12,data.size-12),Charsets.UTF_8)
    }
    private fun encrypt(id:String,key:String)=java.util.Base64.getEncoder().encodeToString(seal(key,id))
    private fun Book.key(id:String)=open(java.util.Base64.getDecoder().decode(keys.getValue(id)),id)

    private fun persist(book:Book):ProfileList {
        val list=book.list
        val rows=org.json.JSONArray()
        for(p in list.rows) rows.put(JSONObject().put("id",p.id).put("name",p.displayName)
            .put("base",p.baseUrl).put("model",p.modelName).put("provider",p.providerPreset.name)
            .put("fast",p.disableThinking).put("modified",p.updatedAt))
        val bytes=seal(JSONObject().put("profiles",rows).put("keys",JSONObject(book.keys))
            .put("active",list.activeProfileId).put("auto",list.auto).toString())
        // AtomicFile.finishWrite may only log a failed rename. Surface errors
        // instead of reporting success and re-migrating the legacy record.
        val temp=File(file.baseFile.parentFile,"billio-ai.pending")
        try {
            temp.outputStream().use { it.write(bytes); it.fd.sync() }
            java.nio.file.Files.move(temp.toPath(),file.baseFile.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } finally { temp.delete() }
        return list
    }
    private fun load():Book {
        if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists()) return Book(ProfileList(),emptyMap())
        val obj=JSONObject(open(file.readFully()))
        val auto=obj.getBoolean("auto")
        if(!obj.has("profiles")) {
            val base=obj.getString("base")
            val model=obj.getString("model")
            val provider=ProviderPreset.entries.firstOrNull { it!=ProviderPreset.CUSTOM && URI(it.url).host==URI(base).host }
                ?: ProviderPreset.CUSTOM
            val name=when {
                provider!=ProviderPreset.CUSTOM -> provider.title
                model.startsWith("glm",true) -> "智谱 GLM"
                model.startsWith("qwen",true) -> "阿里百炼"
                model.startsWith("deepseek",true) -> "DeepSeek"
                else -> "默认配置"
            }
            val p=CloudModelProfile(displayName=name,providerPreset=provider,baseUrl=base,modelName=model,
                disableThinking=base.trimEnd('/')==DEEPSEEK,updatedAt=System.currentTimeMillis())
            val key=obj.getString("key")
            p.config(key,auto).validate()
            val book=Book(ProfileList(listOf(p),p.id,auto),mapOf(p.id to encrypt(p.id,key)))
            persist(book)
            return book
        }
        val array=obj.getJSONArray("profiles")
        val rows=List(array.length()) { i ->
            val row=array.getJSONObject(i)
            CloudModelProfile(row.getString("id"),row.getString("name"),ProviderPreset.valueOf(row.getString("provider")),
                row.getString("base"),row.getString("model"),row.getBoolean("fast"),row.getLong("modified"))
        }
        return Book(ProfileList(rows,obj.optString("active").ifBlank { null },auto),
            rows.associate { it.id to obj.getJSONObject("keys").getString(it.id) })
    }

    private inline fun <T> access(block:(Book)->T):T = synchronized(this) {
        try { block(load()) }
        catch(e:Clarify) { throw e }
        catch(_:Exception) { throw Clarify("无法读写加密配置，原配置已保留。") }
    }
    fun profiles()=access { it.list }
    fun read()=access { book -> book.list.active?.let { it.config(book.key(it.id),book.list.auto) } ?: AiConfig() }
    private fun resolve(book:Book,p:CloudModelProfile,input:String,from:String?):AiConfig {
        val source=book.list.rows.find { it.id==from }
        val key=if(input.isNotBlank()) input.trim() else if(source!=null && source.baseUrl.trimEnd('/')==p.baseUrl.trimEnd('/'))
            book.key(source.id) else ""
        return p.config(key,false).also { it.validate() }
    }
    fun draft(p:CloudModelProfile,input:String,from:String?)=access { resolve(it,p,input,from) }
    fun saveProfile(profile:CloudModelProfile,input:String,from:String?)=access { book ->
        val p=profile.copy(displayName=profile.displayName.trim().ifBlank { profile.providerPreset.title+" · "+profile.modelName },
            updatedAt=System.currentTimeMillis())
        val key=resolve(book,p,input,from).key
        ensure(listOf(p.displayName,p.modelName,p.baseUrl).none { it==key || (key.length>=6 && key in it) },"请勿在名称或地址中填写密钥。")
        val list=book.list
        val rows=if(list.rows.any { it.id==p.id }) list.rows.map { if(it.id==p.id) p else it } else list.rows+p
        persist(Book(ProfileList(rows,list.activeProfileId ?: p.id,list.auto),book.keys+(p.id to encrypt(p.id,key))))
    }
    fun select(id:String)=access { book ->
        ensure(book.list.rows.any { it.id==id },"配置已删除。")
        persist(book.copy(list=book.list.copy(activeProfileId=id)))
    }
    fun automatic(enabled:Boolean)=access { book ->
        ensure(!enabled || book.list.active!=null,"请先添加云端配置。")
        persist(book.copy(list=book.list.copy(auto=enabled)))
    }
    fun delete(id:String)=access { book ->
        val rows=book.list.rows.filterNot { it.id==id }
        val active=book.list.activeProfileId?.takeUnless { it==id } ?: rows.firstOrNull()?.id
        persist(Book(ProfileList(rows,active,active!=null && book.list.auto),book.keys-id))
    }
}
