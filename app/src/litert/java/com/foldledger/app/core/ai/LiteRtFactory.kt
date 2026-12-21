package com.foldledger.app.core.ai

/** No native initialization until the first call to open. */
internal class LiteRtFactory:RuntimeFactory {
    override fun open(model:InstalledModel,gpu:Boolean):NativeEngine {
        val engine=LiteRtBridge(model.file.absolutePath,model.cache.absolutePath,gpu)
        return object:NativeEngine {
            override fun close()=engine.close()
            override fun conversation(system:String):NativeConversation {
                val chat=engine.open(system)
                return object:NativeConversation {
                    override fun start(prompt:String,done:(Result<String>)->Unit) {
                        chat.stream(prompt) { text,error ->
                            done(if(error==null) Result.success(text) else Result.failure(error))
                        }
                    }
                    override fun cancel()=chat.cancel()
                    override fun close()=chat.close()
                }
            }
        }
    }
}
