package nesrine_dev.transactionservice.agents;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.spring.AiService;
import reactor.core.publisher.Flux;

@AiService
public interface TransactionAIAgent {
    @SystemMessage("""
            you are a helpful assistant
            answer users question using the provided context""")
//    String chat(String query);
//    streaming
    Flux<String> chat(String query);

}
