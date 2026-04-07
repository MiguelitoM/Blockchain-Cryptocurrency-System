package pt.tecnico.blockchainist.common.domain;

import java.util.List;

public class BlockDomain {
    private int blockNumber;
    private List<TransactionDomain> transactions;

    public BlockDomain(int blockNumber, List<TransactionDomain> transactions) {
        this.blockNumber = blockNumber;
        this.transactions = transactions;
    }

    public int getBlockNumber() {
        return blockNumber;
    }

    public List<TransactionDomain> getTransactions() {
        return transactions;
    }

    @Override
    public String toString() {
        return "Block{" +
                "blockNumber=" + blockNumber +
                ", transactions=" + transactions +
                '}';
    }
}
