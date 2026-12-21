package com.foldledger.app.core.ai

import android.content.Context
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Network
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal fun downloadReason(e:Exception)=when(e) {
    is Clarify -> e.reason.trimEnd('。')
    is java.net.SocketTimeoutException -> "连接或读取超时，当前网络可能无法直连该源"
    is java.net.UnknownHostException -> "无法解析域名，请检查网络或 DNS"
    is java.net.ConnectException -> "连接失败，请检查网络或下载源"
    is javax.net.ssl.SSLException -> "安全连接失败，请检查证书和系统时间"
    is java.net.SocketException -> "网络连接中断"
    is java.net.ProtocolException -> "响应或重定向异常"
    is FileNotFoundException -> "无法写入模型文件，请检查可用空间"
    else -> "传输失败（"+e.javaClass.simpleName+"）"
}

internal fun unmeteredWifi(app:Context):Network? {
    val net=app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val active=net.activeNetwork ?: return null
    val caps=net.getNetworkCapabilities(active) ?: return null
    return active.takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
}

internal data class ModelSpec(val id:String, val label:String, val size:Long, val sha:String,
    val revision:String, val hint:String) {
    val filename=label+"_dynamic_wi4b32_afp32.litertlm"
    val sources=listOf("hf-mirror.net","hf-mirror.com","huggingface.co").map {
        "https://$it/litert-community/$label/resolve/$revision/$filename"
    }
    val url get()=sources.first()
}
internal val modelCatalog=listOf(
    ModelSpec("q06","Qwen3-0.6B",343490560,
        "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0",
        "8d42ab5f1db14cad987fac57aeb17d070f9e180d","建议 6 GB 内存 · 轻量闲聊与日常记账"),
    ModelSpec("q17","Qwen3-1.7B",977184032,
        "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8",
        "3e71fdc616e563401dead2e0992fbf39c79390f6","建议 8 GB 以上内存 · 更适合复杂指令")
)

internal data class ModelState(val bytes:Long=0, val speed:Long=0, val ready:Boolean=false,
    val busy:Boolean=false, val message:String="",val cache:Long=0, val importing:Boolean=false) {
    val used get()=bytes+cache
}

internal data class InstalledModel(val spec:ModelSpec,val file:File,val cache:File)

internal class ModelStore(private val root:File,private val caches:File) {
    fun installed(m:ModelSpec)=InstalledModel(m,root.resolve(m.id+".litertlm"),caches.resolve(m.id))
    fun part(m:ModelSpec)=root.resolve(m.id+".part")
    fun inspect(m:ModelSpec):ModelState {
        val model=installed(m)
        val bytes=model.file.length()
        val cache=model.cache.walk().filter { it.isFile }.sumOf { it.length() }
        return ModelState(bytes+part(m).length(),ready=bytes==m.size,cache=cache)
    }
    fun prepare(m:ModelSpec) {
        check(root.mkdirs() || root.isDirectory)
        ensure(!installed(m).file.exists(),"请先删除已有模型。")
        val required=2*m.size-part(m).length()
        ensure(root.usableSpace >= required,"存储空间不足，需至少 "+((required+999999)/1000000)+" MB。")
    }
    fun remove(m:ModelSpec) {
        val model=installed(m)
        check(!model.cache.exists() || model.cache.deleteRecursively())
        Files.deleteIfExists(part(m).toPath())
        Files.deleteIfExists(model.file.toPath())
    }

    suspend fun receive(m:ModelSpec,stream:InputStream,start:Long,progress:(Long,Long)->Unit) {
        val temp=part(m)
        require(start==0L || start==temp.length())
        val buffer=ByteArray(128*1024)
        var count=start
        var last=start
        var at=System.nanoTime()
        FileOutputStream(temp,start>0).use { output ->
            while(true) {
                currentCoroutineContext().ensureActive()
                val n=stream.read(buffer)
                if(n<0) break
                ensure(count+n<=m.size,"文件大小不符，请核对模型版本。")
                output.write(buffer,0,n)
                count+=n
                val now=System.nanoTime()
                if(now-at>=250_000_000L) {
                    progress(count,(count-last)*1_000_000_000L/(now-at))
                    last=count
                    at=now
                }
            }
            output.fd.sync()
        }
        ensure(count==m.size,"传输中断，可继续下载。")
        progress(count,0)
        val hash=MessageDigest.getInstance("SHA-256")
        temp.inputStream().use {
            while(true) {
                currentCoroutineContext().ensureActive()
                val n=it.read(buffer)
                if(n<0) break
                hash.update(buffer,0,n)
            }
        }
        if(hash.digest().joinToString("") { "%02x".format(it) }!=m.sha) {
            Files.deleteIfExists(temp.toPath())
            throw Clarify("校验失败，请选择对应版本的完整文件。")
        }
        currentCoroutineContext().ensureActive()
        Files.move(temp.toPath(),installed(m).file.toPath(),StandardCopyOption.ATOMIC_MOVE)
    }
    suspend fun download(m:ModelSpec,url:String,client:OkHttpClient,register:(Call)->Unit,progress:(Long,Long)->Unit) {
        val routes=if(url.isBlank()) m.sources else listOf(url)
        val failures=mutableListOf<String>()
        for((index,route) in routes.withIndex()) {
            currentCoroutineContext().ensureActive()
            try {
                return transfer(m,route,client,register,progress)
            } catch(e:Exception) {
                currentCoroutineContext().ensureActive()
                if(e is CancellationException || e is IllegalArgumentException) throw e
                if(e is Clarify && e.reason.contains("Wi-Fi")) throw e
                if(e is IOException && e.message.orEmpty().contains("ENOSPC"))
                    throw Clarify("存储空间不足，请释放空间后重试。")
                val reason=downloadReason(e)
                failures+=if(routes.size==1) reason else "线路 "+(index+1)+" "+reason
            }
        }
        throw Clarify(failures.joinToString("；")+"。可换自定义直链或从本地导入。")
    }

    private suspend fun transfer(m:ModelSpec,url:String,client:OkHttpClient,register:(Call)->Unit,progress:(Long,Long)->Unit) {
        val offset=part(m).length()
        if(offset==m.size) return receive(m,ByteArrayInputStream(byteArrayOf()),offset,progress)
        val request=Request.Builder().url(url).header("User-Agent","Billio/Android (Model Downloader)").header("Accept-Encoding","identity").apply {
            if(offset>0) header("Range","bytes=$offset-")
        }.build()
        require(request.url.isHttps && request.url.username.isEmpty() && request.url.password.isEmpty())
        val call=client.newCall(request)
        register(call)
        currentCoroutineContext().ensureActive()
        call.execute().use { response ->
            val start=when(response.code) {
                200 -> 0L // Server ignored Range. Always truncate before writing.
                206 -> {
                    ensure(response.header("Content-Range")=="bytes $offset-${m.size-1}/${m.size}",
                        "镜像返回的续传范围不符，请切换地址。")
                    offset
                }
                404 -> throw Clarify("文件地址 404")
                401,403 -> throw Clarify("HTTP "+response.code+" 需鉴权或无访问权限")
                else -> throw Clarify("HTTP "+response.code)
            }
            ensure(response.request.url.isHttps,"下载地址重定向到非 HTTPS 链接。")
            ensure(response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase() !in
                setOf("text/html","application/xhtml+xml","application/json"),"返回网页或错误信息，请检查文件直链。")
            val body=requireNotNull(response.body)
            ensure(body.contentLength() in listOf(-1L,m.size-start),"文件大小不符，请核对直链。")
            receive(m,body.byteStream(),start,progress)
        }
    }
}

/** No model I/O until the manager is requested. Work is scoped to the foreground process. */
internal class LocalModelManager(private val app:Context, private val engine:OnDeviceAiEngine,
    private val catalog:List<ModelSpec> = modelCatalog,
    private val primaryAbi:String? = android.os.Build.SUPPORTED_ABIS.firstOrNull()):DeviceInference {
    override fun current():String? {
        val id=selection.value ?: return null
        val model=active()
        if(available && model!=null && model.file.length()==model.spec.size) return id
        if(selection.compareAndSet(id,null)) {
            prefs.edit().remove("model").apply()
            engine.trim()
        }
        return null
    }
    override suspend fun respond(id:String,system:String,prompt:String):String {
        val model=active()?.takeIf { it.spec.id==id } ?: throw Clarify("请重新选择本地模型。")
        ensure(model.file.length()==model.spec.size,"模型文件缺失，请重新导入。")
        return engine.generate(model,system,prompt) { selection.value==id && model.file.exists() }
    }
    val status get()=engine.status
    // arm64 emulation advertises a secondary ABI, but LiteRT 0.19.0 can SIGSEGV
    // in native CPU discovery before initialize() returns on that bridge.
    val available get()=engine.available && primaryAbi=="arm64-v8a"
    val unavailableReason get()=if(engine.available) "端侧推理需要原生 arm64 设备。" else "此安装包不含端侧运行库。"
    fun trim()=engine.trim()
    fun away()=engine.away()

    private val store=ModelStore(app.filesDir.resolve("ai_models"),app.cacheDir.resolve("litertlm"))
    private val prefs=app.getSharedPreferences("device_models",Context.MODE_PRIVATE)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val client by lazy { OkHttpClient.Builder().followRedirects(true).followSslRedirects(true)
        .connectTimeout(15,TimeUnit.SECONDS).readTimeout(120,TimeUnit.SECONDS).build() }
    private val lock=Mutex()
    private val state=MutableStateFlow<Map<String,ModelState>>(emptyMap())
    val states=state.asStateFlow()
    private val selection=MutableStateFlow(prefs.getString("model",null)?.takeIf { available && catalog.any { m -> it==m.id } })
    val selected=selection.asStateFlow()
    private var job:Job?=null
    @Volatile private var call:Call?=null
    @Volatile private var input:InputStream?=null
    @Volatile private var running:String?=null
    private fun update(m:ModelSpec,value:ModelState) { state.update { it+(m.id to value) } }
    fun active()=catalog.firstOrNull { it.id==selection.value }?.let(store::installed)
    fun refresh()=scope.launch {
        lock.withLock { for(m in catalog) if(running!=m.id) {
            val info=store.inspect(m)
            update(m,info.copy(message=state.value[m.id]?.message.orEmpty()))
            if(selection.value==m.id && (!info.ready || !available)) selectLocked(null)
        } }
    }
    private suspend fun selectLocked(m:ModelSpec?) {
        if(selection.value==m?.id) return
        selection.value=null
        engine.unload()
        prefs.edit().putString("model",m?.id).apply()
        selection.value=m?.id
    }
    suspend fun select(m:ModelSpec?)=withContext(Dispatchers.IO) {
        lock.withLock {
            if(m!=null) {
                ensure(m in catalog && store.inspect(m).ready,"请先下载或导入模型。")
                ensure(available,unavailableReason)
            }
            selectLocked(m)
        }
    }
    fun download(m:ModelSpec,url:String,allowMetered:Boolean)=start(m,null,url.trim(),allowMetered)
    fun import(m:ModelSpec,uri:Uri)=start(m,uri,"")
    @OptIn(DelicateCoroutinesApi::class)
    private fun start(m:ModelSpec,uri:Uri?,url:String,allowMetered:Boolean=false)=scope.launch {
        lock.withLock {
            if(!available || m !in catalog || running!=null) return@withLock
            running=m.id
            update(m,store.inspect(m).copy(busy=true,importing=uri!=null))
            job=scope.launch(start=CoroutineStart.ATOMIC) {
                var error=""
                try {
                    store.prepare(m)
                    val progress={ bytes:Long,speed:Long ->
                        update(m,ModelState(bytes,speed,busy=true,importing=uri!=null,
                            message=if(bytes==m.size) "正在校验…" else ""))
                    }
                    if(uri==null) {
                        val wifi=if(allowMetered) null else unmeteredWifi(app)
                            ?: throw Clarify("仅限 Wi-Fi 下载，当前未连接非计费 Wi-Fi。")
                        // Bind the entire request, including DNS and redirects, to the approved network.
                        val transport=if(wifi==null) client else client.newBuilder()
                            .socketFactory(wifi.socketFactory).dns(object:Dns {
                                override fun lookup(hostname:String)=wifi.getAllByName(hostname).toList()
                            }).build()
                        store.download(m,url,transport,{ call=it }) { bytes,speed ->
                            if(wifi!=null && wifi!=unmeteredWifi(app)) throw Clarify("Wi-Fi 已改变，下载已暂停。")
                            progress(bytes,speed)
                        }
                    } else {
                        require(uri.scheme=="content")
                        requireNotNull(app.contentResolver.openInputStream(uri)).use {
                            input=it
                            store.receive(m,it,0,progress)
                        }
                    }
                } catch(e:Clarify) { error=e.reason }
                catch(_:IllegalArgumentException) { error="请使用 HTTPS 模型直链或选择本地文件。" }
                catch(e:Exception) { error=if(uri==null) downloadReason(e) else "导入中断，请重新选择文件。" }
                finally {
                    withContext(NonCancellable) {
                        call=null
                        input=null
                        if(uri!=null && !store.installed(m).file.exists()) store.part(m).delete()
                        update(m,store.inspect(m).copy(message=error))
                        running=null
                    }
                }
            }
        }
    }
    private suspend fun stop(m:ModelSpec) {
        if(running!=m.id) return
        job?.cancel()
        call?.cancel()
        runCatching { input?.close() }
        job?.join()
    }
    fun pause()=scope.launch {
        lock.withLock {
            val m=catalog.firstOrNull { it.id==running } ?: return@withLock
            stop(m)
            update(m,store.inspect(m))
        }
    }
    fun remove(m:ModelSpec)=scope.launch {
        lock.withLock {
            require(m in catalog)
            stop(m)
            update(m,store.inspect(m).copy(busy=true,message="正在清理…"))
            try {
                if(selection.value==m.id) selectLocked(null)
                if(prefs.getString("model",null)==m.id) prefs.edit().remove("model").apply()
                store.remove(m)
                update(m,store.inspect(m))
            } catch(_:Exception) {
                update(m,store.inspect(m).copy(message="未能完全删除，请重试。"))
            }
        }
    }
}
