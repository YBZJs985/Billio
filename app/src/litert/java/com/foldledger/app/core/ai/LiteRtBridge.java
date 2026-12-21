package com.foldledger.app.core.ai;

import com.google.ai.edge.litertlm.*;
import java.util.Collections;
import java.util.function.BiConsumer;

/** Isolated 0.19.0 binding. All methods are called on the serialized runtime owner. */
public final class LiteRtBridge implements AutoCloseable {
    private final Engine engine;

    public LiteRtBridge(String path, String cache, boolean gpu) {
        Backend backend = gpu ? new Backend.GPU() : new Backend.CPU();
        Engine candidate = new Engine(new EngineConfig(path, backend, null, null, 4096, null, cache));
        candidate.initialize();
        engine = candidate;
    }

    public Chat open(String system) {
        return new Chat(engine.createConversation(new ConversationConfig(Contents.Companion.of(system),
            Collections.emptyList(), Collections.emptyList(),new SamplerConfig(1,1.0,0.1,42))));
    }

    @Override public void close() { engine.close(); }

    public static final class Chat implements AutoCloseable {
        private final Conversation conversation;
        Chat(Conversation conversation) { this.conversation = conversation; }

        public void stream(String prompt, BiConsumer<String,Throwable> done) {
            StringBuffer output = new StringBuffer();
            conversation.sendMessageAsync(prompt, new MessageCallback() {
                @Override public void onMessage(Message message) {
                    for (Content content : message.getContents().getContents()) {
                        if (content instanceof Content.Text) output.append(((Content.Text) content).getText());
                    }
                }
                @Override public void onError(Throwable t) { done.accept(null,t); }
                @Override public void onDone() { done.accept(output.toString(),null); }
            }, Collections.emptyMap(), null,null,null,384,new ThinkingConfig(false));
        }

        public void cancel() { conversation.cancelProcess(); }
        @Override public void close() { conversation.close(); }
    }
}
