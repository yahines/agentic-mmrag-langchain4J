package nesrine_dev.transactionservice.web;

import dev.langchain4j.model.chat.ChatLanguageModel;
import nesrine_dev.transactionservice.agents.TransactionAIAgent;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@CrossOrigin
public class AIAssistantController {

    private TransactionAIAgent transactionAIAgent;
    public  AIAssistantController(TransactionAIAgent transactionAIAgent) {
        this.transactionAIAgent = transactionAIAgent;
    }

    @GetMapping("/askAssistant")
    public Flux<String> chat(@RequestParam(defaultValue = "Bonjour") String query) {
        return transactionAIAgent.chat(query);
    }
}
