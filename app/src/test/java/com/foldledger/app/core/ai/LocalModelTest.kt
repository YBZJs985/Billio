package com.foldledger.app.core.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class LocalModelTest {
    private val payload="LITERTLM sample".toByteArray()
    private val spec=ModelSpec("fixture","fixture",payload.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) },"","")
    private val app get()=ApplicationProvider.getApplicationContext<Context>()
    private val store get()=ModelStore(File(app.filesDir,"ai_models"),File(app.cacheDir,"litertlm"))
    @Before fun reset() { store.remove(spec) }

    @Test fun mirrorFallbackRejectsHtmlAndExplainsFailures()=runBlocking {
        val s=store
        s.prepare(spec)
        val hosts=mutableListOf<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val request=chain.request()
            assertTrue(request.header("User-Agent").orEmpty().isNotEmpty())
            hosts+=request.url.host
            val code=if(hosts.size==1) 404 else 200
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .header("Content-Type",if(hosts.size==2) "text/html; charset=UTF-8" else "application/octet-stream")
                .body(payload.toResponseBody()).build()
        }.build()
        s.download(spec,"",client,{},{_,_->})
        assertEquals(listOf("hf-mirror.net","hf-mirror.com","huggingface.co"),hosts)
        assertTrue(s.inspect(spec).ready)
        s.remove(spec)
        hosts.clear()
        val error=runCatching { s.download(spec,"https://example.invalid/model",client,{},{_,_->}) }.exceptionOrNull()
        assertTrue((error as Clarify).reason.contains("404"))
        assertTrue(downloadReason(java.net.SocketTimeoutException()).contains("超时"))
        assertTrue(downloadReason(java.net.UnknownHostException()).contains("DNS"))
    }

    @Test fun translatedArmNeverOpensJniAndStillAllowsRemoval()=runBlocking {
        val s=store
        s.prepare(spec)
        s.receive(spec,payload.inputStream(),0) { _,_-> }
        val engine=OnDeviceAiEngine(RuntimeFactory { _,_-> error("must not initialize JNI") })
        val arm=LocalModelManager(app,engine,listOf(spec),"arm64-v8a")
        arm.select(spec)
        val translated=LocalModelManager(app,engine,listOf(spec),"x86_64")
        assertFalse(translated.available)
        assertNull(translated.current())
        assertTrue(runCatching { translated.select(spec) }.exceptionOrNull() is Clarify)
        translated.remove(spec).join()
        assertEquals(0L,s.inspect(spec).used)
    }

    @Test fun rangeAndHashAndServerIgnoringRange()=runBlocking {
        val s=store
        for(code in listOf(206,200,416,400)) {
            s.prepare(spec)
            s.part(spec).writeBytes(payload.take(3).toByteArray())
            val client=OkHttpClient.Builder().addInterceptor { chain ->
                assertEquals("bytes=3-",chain.request().header("Range"))
                val data=if(code==206) payload.copyOfRange(3,payload.size) else payload
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(if(code==400) 206 else code).message("test")
                    .header("Content-Range","bytes "+(if(code==400) 2 else 3)+"-"+(payload.size-1)+"/"+payload.size)
                    .body(data.toResponseBody()).build()
            }.build()
            val result=runCatching { s.download(spec,"https://example.invalid/model",client,{},{_,_->}) }
            if(code>=400) {
                assertTrue(result.isFailure)
                assertFalse(s.inspect(spec).ready)
                assertEquals(3L,s.part(spec).length())
            } else {
                result.getOrThrow()
                assertTrue(s.inspect(spec).ready)
                assertArrayEquals(payload,s.installed(spec).file.readBytes())
            }
            s.remove(spec)
        }
        s.prepare(spec)
        assertTrue(runCatching { s.receive(spec,ByteArray(payload.size).inputStream(),0) { _,_-> } }.isFailure)
        assertEquals(0L,s.inspect(spec).used)
    }

    @Test fun deletingActiveStreamCancelsBeforeClosingAndRemovesCache()=runBlocking {
        val calls=CopyOnWriteArrayList<String>()
        val threads=CopyOnWriteArrayList<Thread>()
        val started=CompletableDeferred<Unit>()
        val s=store
        s.prepare(spec)
        s.receive(spec,payload.inputStream(),0) { _,_-> }
        var finish:((Result<String>)->Unit)?=null
        fun event(name:String) { calls.add(name); threads.add(Thread.currentThread()) }
        val engine=OnDeviceAiEngine(RuntimeFactory { model,gpu ->
            event(if(gpu) "gpu" else "cpu")
            if(gpu) error("no driver")
            model.cache.resolve("compiled").writeText("compiled")
            object:NativeEngine {
                override fun close() { event("engine.close") }
                override fun conversation(system:String)=object:NativeConversation {
                    override fun start(prompt:String,done:(Result<String>)->Unit) {
                        event("start"); finish=done; started.complete(Unit)
                    }
                    override fun cancel() { event("cancel");finish!!(Result.failure(IllegalStateException())) }
                    override fun close() { event("chat.close") }
                }
            }
        })
        val manager=LocalModelManager(app,engine,listOf(spec),"arm64-v8a")
        manager.select(spec)
        assertTrue(calls.isEmpty())
        val reply=async { manager.respond(spec.id,"system","text") }
        withTimeout(3000) { started.await() }
        assertTrue(s.inspect(spec).used>payload.size)
        withTimeout(3000) { manager.remove(spec).join() }
        assertTrue(reply.isCancelled)
        assertNull(manager.current())
        assertEquals(0L,s.inspect(spec).used)
        assertEquals(listOf("gpu","cpu","start","cancel","chat.close","engine.close"),calls)
        assertEquals(1,threads.distinct().size)
        engine.unload()
        assertEquals(6,calls.size)
    }

    @Test fun lateInitializationIsNeverUsedAfterDelete()=runBlocking {
        val loading=CompletableDeferred<Unit>()
        val ready=java.util.concurrent.CountDownLatch(1)
        var closes=0
        val engine=OnDeviceAiEngine(RuntimeFactory { _,_->
            loading.complete(Unit)
            ready.await(3,java.util.concurrent.TimeUnit.SECONDS)
            object:NativeEngine {
                override fun close() { closes++ }
                override fun conversation(system:String):NativeConversation=error("stale model")
            }
        })
        val s=store
        s.prepare(spec)
        s.receive(spec,payload.inputStream(),0) { _,_-> }
        val manager=LocalModelManager(app,engine,listOf(spec),"arm64-v8a")
        manager.select(spec)
        val reply=async { runCatching { manager.respond(spec.id,"","") } }
        withTimeout(3000) { loading.await() }
        val deletion=manager.remove(spec)
        withTimeout(3000) { while(manager.current()!=null) delay(5) }
        ready.countDown()
        withTimeout(3000) { deletion.join() }
        assertTrue(runCatching { reply.await().getOrThrow() }.isFailure)
        assertEquals(1,closes)
        assertEquals(0L,s.inspect(spec).used)
    }
}
