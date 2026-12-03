package nesrine_dev.transactionservice.web;

import org.springframework.web.bind.annotation.*;
import dev.langchain4j.model.chat.ChatLanguageModel;

@RestController
@CrossOrigin
public class ChatController {

    private ChatLanguageModel chatLanguageModel;

    public ChatController(ChatLanguageModel chatLanguageModel) {
        this.chatLanguageModel = chatLanguageModel;
    }

    @GetMapping("/chat")
    public String chat(@RequestParam(defaultValue = "Bonjour") String question) {
        return chatLanguageModel.chat(question);
    }
}
