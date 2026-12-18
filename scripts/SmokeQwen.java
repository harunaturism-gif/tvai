import com.google.ai.edge.litertlm.*;
import java.util.Map;

// Linux JVM smoke test. Use the same version and weights as the Android module.
class SmokeQwen {
  public static void main(String[] args) {
    var config=new EngineConfig(args[0], new Backend.CPU(2),null,null,1280,null,args[1]);
    try(var engine=new Engine(config)) {
      engine.initialize();
      try(var conversation=engine.createConversation(new ConversationConfig())) {
        var answer=conversation.sendMessage("Responde numa frase em português. Qual é a diferença entre uma série e um filme?",Map.of()).toString();
        if(answer.isBlank()) throw new IllegalStateException("Empty output");
        System.out.println(answer);
      }
    }
  }
}
