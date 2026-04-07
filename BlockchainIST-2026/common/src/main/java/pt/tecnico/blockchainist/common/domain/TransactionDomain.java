package pt.tecnico.blockchainist.common.domain;

import pt.tecnico.blockchainist.common.domain.operation.OperationDomain;

public class TransactionDomain {
    private String id;
    private OperationDomain operation;

    public TransactionDomain(String id, OperationDomain operation) {
        this.id = id;
        this.operation = operation;
    }

    public String getId() {
        return id;
    }

    public OperationDomain getOperation() {
        return operation;
    }

    @Override
    public String toString() {
        return "Transaction{" +
                "id='" + id + '\'' +
                ", operation=" + operation +
                '}';
    }
}
