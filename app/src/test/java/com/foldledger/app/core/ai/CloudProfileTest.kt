package com.foldledger.app.core.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.*
import javax.crypto.*
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class CloudProfileTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val secret=KeyGenerator.getInstance("AES").generateKey()
    private val vault get()=AiVault(context) { secret }

    @Test fun migrationAndSwitch()=runBlocking {
        val file=context.noBackupFilesDir.resolve("billio-ai.bin")
        val aes=Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.ENCRYPT_MODE,secret)
        val original=JSONObject().put("base",DEEPSEEK).put("model",FAST_MODEL).put("auto",true)
            .put("custom",false).put("key","first-secret")
        file.writeBytes(aes.iv+aes.doFinal(original.toString().toByteArray()))
        val first=vault.profiles().active!!
        assertEquals(first,vault.profiles().rows.single())
        assertEquals("first-secret",vault.read().key)
        val glm=CloudModelProfile(providerPreset=ProviderPreset.ZHIPU)
        vault.saveProfile(glm,"second-secret",null)
        val copy=glm.copy(id="third",modelName="GLM-new")
        vault.saveProfile(copy,"",glm.id)
        assertEquals(first.id,vault.read().profileId)
        assertTrue(vault.read().auto)
        assertEquals("second-secret",vault.draft(copy,"",copy.id).key)
        assertTrue(runCatching { vault.draft(copy.copy(baseUrl="https://else.invalid"),"",copy.id) }.isFailure)
        assertFalse(file.readBytes().decodeToString().contains("second-secret"))
        val db=Room.inMemoryDatabaseBuilder(context,FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        val seen=mutableListOf<AiConfig>()
        val api=ToolGateway(Transport { config,json ->
            seen.add(config)
            assertEquals(config.model,json.getString("model"))
            assertEquals("disabled",json.getJSONObject("thinking").getString("type"))
            JSONObject("""{"choices":[{"message":{"content":"你好"}}]}""")
        })
        val ai=BillioAi(db,{vault.read()},api)
        try {
            for(p in listOf(first,glm,copy)) {
                vault.select(p.id)
                ai.send("喂")
                assertEquals(p.id,seen.last().profileId)
                assertFalse(ai.lastRequest.value.contains("secret"))
            }
            assertEquals(3,seen.size)
            vault.saveProfile(copy.copy(modelName="other"),"",copy.id)
            assertEquals("second-secret",vault.read().key)
            assertEquals("other",vault.read().model)
            assertEquals(copy.id,vault.delete(glm.id).activeProfileId)
            assertEquals(first.id,vault.delete(copy.id).activeProfileId)
            assertNull(vault.delete(first.id).active)
            assertEquals(AiConfig(),vault.read())
            ai.send("喂")
            assertEquals(3,seen.size)
        } finally { db.close() }
    }
    @Test fun qwenThinking() {
        val requests=mutableListOf<JSONObject>()
        val api=ToolGateway(Transport { _,body ->
            requests.add(body)
            JSONObject("""{"choices":[{"message":{"content":"你好"}}]}""")
        })
        val q=CloudModelProfile(providerPreset=ProviderPreset.QWEN_DASHSCOPE)
        for(fast in listOf(true,false)) api.translate(q.copy(disableThinking=fast).config("test-secret",true),"喂",LocalDate.now())
        assertFalse(requests.first().getBoolean("enable_thinking"))
        assertFalse(requests.last().has("thinking") || requests.last().has("enable_thinking"))
    }
}
