package nesrine_dev.transactionservice.agents;

import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import nesrine_dev.transactionservice.entities.Transaction;
import nesrine_dev.transactionservice.entities.TransactionStatus;
import nesrine_dev.transactionservice.repository.TransactionRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
public class TransactionAITools {

    //TODO use service instead of repository directly
    private TransactionRepository transactionRepository;

    public TransactionAITools(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Tool("get all transactions")
    public List<Transaction> getAllTransactions() {
        return transactionRepository.findAll();
    }
    @Tool("get all transactions by account ID")
    public List<Transaction> getTransactionsByAccountId(long accountId) {
        return transactionRepository.findByAccountId(accountId);
    }

    @Tool()
    public Transaction updateTransaction(Long transactionId, TransactionStatus transactionStatus) {
        Transaction transaction = transactionRepository.findById(transactionId).orElse(null);
        transaction.setStatus(transactionStatus);
        return transactionRepository.save(transaction);
    }
}
