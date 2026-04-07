package pt.tecnico.blockchainist.node.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

import pt.tecnico.blockchainist.common.domain.operation.CreateWalletRequestDomain;
import pt.tecnico.blockchainist.common.domain.operation.DeleteWalletRequestDomain;
import pt.tecnico.blockchainist.common.domain.operation.OperationDomain;
import pt.tecnico.blockchainist.common.domain.operation.TransferRequestDomain;
import pt.tecnico.blockchainist.common.domain.BlockDomain;
import pt.tecnico.blockchainist.common.domain.TransactionDomain;

public class NodeState {
    
    // - The set of wallets, indexed by their identifiers, and their owner user identifiers (including the 'bc' wallet)
    // - The balance of each wallet
    // - The transaction ledger (up to A.2, a chain of individual transactions; after B.1, a chain of blocks)

    private static final String CENTRAL_BANK_USER_ID = "BC";
    private static final String CENTRAL_BANK_WALLET_ID = "bc";
    private static final long CENTRAL_BANK_INITIAL_BALANCE = 1000L;

    private static final Map<String, String> USER_ORGANIZATIONS = Map.of(
        "BC", "OrgA",
        "Alice", "OrgA",
        "Bob", "OrgA",
        "Charlie", "OrgA",
        "David", "OrgB",
        "Emma", "OrgB",
        "Fred", "OrgB",
        "Ginger", "OrgC",
        "Henry", "OrgC",
        "Iris", "OrgC"
    );

    private static final class WalletInfo {
        final String ownerUserId;
        long balance;

        WalletInfo(String ownerUserId, long balance) {
            this.ownerUserId = ownerUserId;
            this.balance = balance;
        }
    }

    // walletId -> {ownerUserId, balance}
    private final Map<String, WalletInfo> wallets;

    // A.2: delivered transactions (later can become blocks)
    private final List<BlockDomain> blockchain;

    public NodeState() {
        this.wallets = new HashMap<>();
        this.blockchain = new ArrayList<>();

        // Pre-existing central bank wallet.
        this.wallets.put(CENTRAL_BANK_WALLET_ID,
        new WalletInfo(CENTRAL_BANK_USER_ID, CENTRAL_BANK_INITIAL_BALANCE));
    }

    public boolean isUserFromOrganization(String userId, String organization) {
        String expectedOrg = USER_ORGANIZATIONS.get(userId);
        return expectedOrg != null && expectedOrg.equals(organization);
    }

    private void createWallet(String userId, String walletId) {
        if (wallets.containsKey(walletId)) {
            throw new IllegalArgumentException("Wallet already exists: " + walletId);
        }
        wallets.put(walletId, new WalletInfo(userId, 0L));
    }

    private void deleteWallet(String userId, String walletId) {
        WalletInfo w = wallets.get(walletId);
        if (w == null) {
            throw new NoSuchElementException("Wallet does not exist: " + walletId);
        }
        if (!Objects.equals(w.ownerUserId, userId)) {
            throw new IllegalArgumentException("Wallet does not belong to user " + userId + ": " + walletId);
        }
        if (w.balance != 0L) {
            throw new IllegalArgumentException("Cannot delete wallet with non-zero balance: " + walletId);
        }
        wallets.remove(walletId);
    }

    private void transfer(String srcUserId, String srcWalletId, String dstWalletId, Long amount) {
        if (amount == null || amount <= 0L) {
            throw new IllegalArgumentException("Transfer amount must be positive");
        }

        WalletInfo src = wallets.get(srcWalletId);
        WalletInfo dst = wallets.get(dstWalletId);

        if (src == null) {
            throw new NoSuchElementException("Source wallet does not exist: " + srcWalletId);
        }
        if (dst == null) {
            throw new NoSuchElementException("Destination wallet does not exist: " + dstWalletId);
        }
        if (!Objects.equals(src.ownerUserId, srcUserId)) {
            throw new IllegalArgumentException("Source wallet does not belong to user " + srcUserId + ": " + srcWalletId);
        }
        if (src.balance < amount) {
            throw new IllegalArgumentException("Insufficient funds in wallet " + srcWalletId);
        }

        src.balance -= amount;
        dst.balance += amount;
    }

    public synchronized long readBalance(String walletId) {
        WalletInfo w = wallets.get(walletId);
        if (w == null) {
            throw new NoSuchElementException("Wallet does not exist: " + walletId);
        }
        return w.balance;
    }

    public synchronized void applyTransaction(TransactionDomain transaction) {
        OperationDomain op = transaction.getOperation();
        if (op instanceof CreateWalletRequestDomain) {
            CreateWalletRequestDomain r = (CreateWalletRequestDomain) op;
            createWallet(r.getUserId(), r.getWalletId());
        } else if (op instanceof DeleteWalletRequestDomain) {
            DeleteWalletRequestDomain r = (DeleteWalletRequestDomain) op;
            deleteWallet(r.getUserId(), r.getWalletId());
        } else if (op instanceof TransferRequestDomain) {
            TransferRequestDomain r = (TransferRequestDomain) op;
            transfer(r.getSrcUserId(), r.getSrcWalletId(), r.getDstWalletId(), r.getValue());
        } else {
            throw new IllegalArgumentException("Transaction operation not set");
        }
    }

    public void addBlock(BlockDomain block) {
        blockchain.add(block);
    }

    public synchronized List<BlockDomain> getBlockchainState() {
        return new ArrayList<>(blockchain);
    }
}