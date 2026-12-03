package com.verivault.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.verivault.db.BankRepository;
import com.verivault.model.Account;
import com.verivault.model.AuditBlock;
import com.verivault.model.FraudAlert;
import com.verivault.model.Transaction;
import com.verivault.service.AccountService;
import com.verivault.service.AuditChainService;
import com.verivault.service.TransactionService;
import com.verivault.util.JsonUtil;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

/**
 * Embedded HTTP REST API & Static Frontend Server powered by JDK's com.sun.net.httpserver.
 * Serves both the interactive Web UI (web/) and JSON REST endpoints (/api/*) on port 8080.
 */
public class VeriVaultServer {
    private final int port;
    private final BankRepository repository;
    private final AccountService accountService;
    private final TransactionService transactionService;
    private final AuditChainService auditChainService;
    private final File webRoot;
    private HttpServer server;

    public VeriVaultServer(int port, BankRepository repository, AccountService accountService,
                           TransactionService transactionService, AuditChainService auditChainService,
                           File webRoot) {
        this.port = port;
        this.repository = repository;
        this.accountService = accountService;
        this.transactionService = transactionService;
        this.auditChainService = auditChainService;
        this.webRoot = webRoot;
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newFixedThreadPool(8));

        server.createContext("/api/health", this::handleHealth);
        server.createContext("/api/register", this::handleRegister);
        server.createContext("/api/login", this::handleLogin);
        server.createContext("/api/logout", this::handleLogout);
        server.createContext("/api/me", this::handleMe);
        server.createContext("/api/accounts", this::handleAccounts);
        server.createContext("/api/deposit", this::handleDeposit);
        server.createContext("/api/withdraw", this::handleWithdraw);
        server.createContext("/api/transfer", this::handleTransfer);
        server.createContext("/api/verify-otp", this::handleVerifyOtp);
        server.createContext("/api/transactions", this::handleTransactions);
        server.createContext("/api/fraud-alerts", this::handleFraudAlerts);
        server.createContext("/api/analytics", this::handleAnalytics);
        server.createContext("/api/ledger", this::handleLedger);
        server.createContext("/api/limit", this::handleUpdateLimit);
        server.createContext("/", this::handleStatic);

        server.start();
        System.out.println("=================================================================");
        System.out.println("  VeriVault Banking Server is LIVE at: http://localhost:" + port);
        System.out.println("  Persistence Backend: " + repository.getBackendName());
        System.out.println("  Demo Accounts (PIN: 1234): VV10010001, VV10010002, VV10010003");
        System.out.println("=================================================================");
    }

    public void stop() {
        if (server != null) server.stop(0);
    }

    private void handleHealth(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("system", "VeriVault Banking Transaction System");
        body.put("backend", repository.getBackendName());
        sendJson(ex, 200, body);
    }

    private void handleRegister(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendError(ex, 405, "Method not allowed"); return; }
        try {
            Map<String, String> p = JsonUtil.parseFlatObject(readBody(ex));
            double initDeposit = parseDoubleOrDefault(p.get("initialDeposit"), 0.0);
            Account acc = accountService.registerAccount(
                    p.get("holderName"), p.get("email"), p.get("phone"),
                    p.get("accountType"), p.get("pin"), initDeposit);
            String token = accountService.login(acc.getAccountNumber(), p.get("pin"));
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("token", token);
            res.put("account", accountToMap(acc));
            res.put("message", "Account created successfully!");
            sendJson(ex, 201, res);
        } catch (Exception e) {
            sendError(ex, 400, e.getMessage());
        }
    }

    private void handleLogin(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendError(ex, 405, "Method not allowed"); return; }
        try {
            Map<String, String> p = JsonUtil.parseFlatObject(readBody(ex));
            String identifier = p.getOrDefault("accountNumber", p.get("email"));
            String pin = p.get("pin");
            String token = accountService.login(identifier, pin);
            Account acc = accountService.getAccountByToken(token).orElseThrow();
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("token", token);
            res.put("account", accountToMap(acc));
            res.put("backend", repository.getBackendName());
            sendJson(ex, 200, res);
        } catch (Exception e) {
            sendError(ex, 401, e.getMessage());
        }
    }

    private void handleLogout(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        accountService.logout(extractToken(ex));
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("message", "Logged out successfully.");
        sendJson(ex, 200, res);
    }

    private void handleMe(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized. Please log in."); return; }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("account", accountToMap(acc.get()));
        res.put("backend", repository.getBackendName());
        sendJson(ex, 200, res);
    }

    private void handleAccounts(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        List<Map<String, Object>> list = new ArrayList<>();
        for (Account a : accountService.listAllAccounts()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("accountNumber", a.getAccountNumber());
            item.put("holderName", a.getHolderName());
            item.put("accountType", a.getAccountType());
            item.put("status", a.getStatus());
            list.add(item);
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("accounts", list);
        sendJson(ex, 200, res);
    }

    private void handleDeposit(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendError(ex, 405, "Method not allowed"); return; }
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        try {
            Map<String, String> p = JsonUtil.parseFlatObject(readBody(ex));
            double amount = Double.parseDouble(p.get("amount"));
            TransactionService.TransactionOutcome out = transactionService.deposit(
                    acc.get().getAccountNumber(), amount,
                    p.getOrDefault("category", "Deposit"),
                    p.getOrDefault("description", "Cash/Online Deposit"));
            sendOutcome(ex, out, acc.get().getAccountNumber());
        } catch (Exception e) {
            sendError(ex, 400, e.getMessage());
        }
    }

    private void handleWithdraw(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendError(ex, 405, "Method not allowed"); return; }
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        try {
            Map<String, String> p = JsonUtil.parseFlatObject(readBody(ex));
            double amount = Double.parseDouble(p.get("amount"));
            TransactionService.TransactionOutcome out = transactionService.withdraw(
                    acc.get().getAccountNumber(), amount,
                    p.getOrDefault("category", "Cash Withdrawal"),
                    p.getOrDefault("description", "ATM/Branch Withdrawal"));
            sendOutcome(ex, out, acc.get().getAccountNumber());
        } catch (Exception e) {
            sendError(ex, 400, e.getMessage());
        }
    }

    private void handleTransfer(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendError(ex, 405, "Method not allowed"); return; }
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        try {
            Map<String, String> p = JsonUtil.parseFlatObject(readBody(ex));
            String toAcc = p.get("toAccount");
            double amount = Double.parseDouble(p.get("amount"));
            TransactionService.TransactionOutcome out = transactionService.transfer(
                    acc.get().getAccountNumber(), toAcc, amount,
                    p.getOrDefault("category", "Transfer"),
                    p.getOrDefault("description", "Fund Transfer"));
            sendOutcome(ex, out, acc.get().getAccountNumber());
        } catch (Exception e) {
            sendError(ex, 400, e.getMessage());
        }
    }

    private void handleVerifyOtp(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendError(ex, 405, "Method not allowed"); return; }
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        try {
            Map<String, String> p = JsonUtil.parseFlatObject(readBody(ex));
            TransactionService.TransactionOutcome out = transactionService.verifyOtpAndSettle(
                    p.get("txId"), p.get("otpCode"));
            sendOutcome(ex, out, acc.get().getAccountNumber());
        } catch (Exception e) {
            sendError(ex, 400, e.getMessage());
        }
    }

    private void handleTransactions(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        List<Map<String, Object>> list = new ArrayList<>();
        for (Transaction tx : transactionService.getTransactionsForAccount(acc.get().getAccountNumber())) {
            list.add(txToMap(tx));
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("transactions", list);
        sendJson(ex, 200, res);
    }

    private void handleFraudAlerts(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        List<Map<String, Object>> list = new ArrayList<>();
        for (FraudAlert f : transactionService.getFraudAlertsForAccount(acc.get().getAccountNumber())) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("alertId", f.getAlertId());
            m.put("txId", f.getTxId());
            m.put("accountNumber", f.getAccountNumber());
            m.put("riskScore", f.getRiskScore());
            m.put("triggeredRules", f.getTriggeredRules());
            m.put("actionTaken", f.getActionTaken());
            m.put("createdAt", f.getCreatedAt());
            list.add(m);
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("alerts", list);
        sendJson(ex, 200, res);
    }

    private void handleAnalytics(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        sendJson(ex, 200, transactionService.getAnalyticsForAccount(acc.get().getAccountNumber()));
    }

    private void handleLedger(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        AuditChainService.VerificationResult v = auditChainService.verifyChainIntegrity();
        List<Map<String, Object>> blocks = new ArrayList<>();
        for (AuditBlock b : repository.findAllAuditBlocks()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("blockIndex", b.getBlockIndex());
            m.put("txId", b.getTxId());
            m.put("payloadSummary", b.getPayloadSummary());
            m.put("prevHash", b.getPrevHash());
            m.put("currHash", b.getCurrHash());
            m.put("recordedAt", b.getRecordedAt());
            blocks.add(m);
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("valid", v.isValid());
        res.put("totalBlocks", v.getTotalBlocks());
        res.put("message", v.getMessage());
        res.put("latestHash", v.getLatestHash());
        res.put("blocks", blocks);
        sendJson(ex, 200, res);
    }

    private void handleUpdateLimit(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendError(ex, 405, "Method not allowed"); return; }
        Optional<Account> acc = authenticate(ex);
        if (!acc.isPresent()) { sendError(ex, 401, "Unauthorized."); return; }
        try {
            Map<String, String> p = JsonUtil.parseFlatObject(readBody(ex));
            double newLimit = Double.parseDouble(p.get("dailyLimit"));
            Account updated = accountService.updateDailyLimit(acc.get().getAccountNumber(), newLimit);
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("account", accountToMap(updated));
            res.put("message", "Daily spending limit updated.");
            sendJson(ex, 200, res);
        } catch (Exception e) {
            sendError(ex, 400, e.getMessage());
        }
    }

    private void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (path == null || "/".equals(path)) path = "/index.html";
        if (path.contains("..")) { sendError(ex, 403, "Forbidden"); return; }
        File target = new File(webRoot, path.substring(1));
        if (!target.exists() || target.isDirectory()) {
            sendError(ex, 404, "File not found: " + path);
            return;
        }
        String contentType = guessContentType(target.getName());
        byte[] bytes = Files.readAllBytes(target.toPath());
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void sendOutcome(HttpExchange ex, TransactionService.TransactionOutcome out, String accNum) throws IOException {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("transaction", txToMap(out.getTransaction()));
        res.put("message", out.getMessage());
        res.put("triggeredRules", out.getTriggeredRules());
        accountService.findByAccountNumber(accNum).ifPresent(a -> res.put("account", accountToMap(a)));
        sendJson(ex, 200, res);
    }

    private Map<String, Object> accountToMap(Account a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("accountNumber", a.getAccountNumber());
        m.put("holderName", a.getHolderName());
        m.put("email", a.getEmail());
        m.put("phone", a.getPhone());
        m.put("accountType", a.getAccountType());
        m.put("balance", a.getBalance());
        m.put("dailyLimit", a.getDailyLimit());
        m.put("status", a.getStatus());
        m.put("createdAt", a.getCreatedAt());
        return m;
    }

    private Map<String, Object> txToMap(Transaction tx) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("txId", tx.getTxId());
        m.put("fromAccount", tx.getFromAccount());
        m.put("toAccount", tx.getToAccount());
        m.put("txType", tx.getTxType());
        m.put("category", tx.getCategory());
        m.put("amount", tx.getAmount());
        m.put("description", tx.getDescription());
        m.put("riskScore", tx.getRiskScore());
        m.put("status", tx.getStatus());
        m.put("otpCode", "FLAGGED_OTP".equals(tx.getStatus()) ? tx.getOtpCode() : null);
        m.put("createdAt", tx.getCreatedAt());
        return m;
    }

    private Optional<Account> authenticate(HttpExchange ex) {
        return accountService.getAccountByToken(extractToken(ex));
    }

    private String extractToken(HttpExchange ex) {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return ex.getRequestHeaders().getFirst("X-Auth-Token");
    }

    private boolean handleCorsPreflight(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-Auth-Token");
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    private void sendJson(HttpExchange ex, int status, Map<String, Object> body) throws IOException {
        byte[] bytes = JsonUtil.mapToJson(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("error", message != null ? message : "Request failed");
        sendJson(ex, status, err);
    }

    private String readBody(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[1024];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }

    private double parseDoubleOrDefault(String s, double defVal) {
        if (s == null || s.trim().isEmpty()) return defVal;
        return Double.parseDouble(s.trim());
    }

    private String guessContentType(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".html")) return "text/html; charset=UTF-8";
        if (lower.endsWith(".css"))  return "text/css; charset=UTF-8";
        if (lower.endsWith(".js"))   return "application/javascript; charset=UTF-8";
        if (lower.endsWith(".svg"))  return "image/svg+xml";
        if (lower.endsWith(".png"))  return "image/png";
        if (lower.endsWith(".json")) return "application/json; charset=UTF-8";
        return "application/octet-stream";
    }
}
