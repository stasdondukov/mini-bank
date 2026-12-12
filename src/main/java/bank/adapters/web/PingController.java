package bank.adapters.web;

import bank.BankService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class PingController {
    private final BankService bankService;

    public PingController(BankService bankService) {
        this.bankService = bankService;
    }

    @GetMapping("/api/ping")
    public Map<String, String> ping() {
        bankService.totalBalance();
        return Map.of("status", "ok");
    }
}
