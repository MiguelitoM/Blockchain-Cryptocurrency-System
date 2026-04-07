package pt.tecnico.blockchainist.common.domain.operation;

public class DeleteWalletRequestDomain extends OperationDomain {
    private String id;
    private String userId;
    private String walletId;

    public DeleteWalletRequestDomain(String id, String userId, String walletId) {
        this.id = id;
        this.userId = userId;
        this.walletId = walletId;
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getWalletId() {
        return walletId;
    }

    @Override
    public String toString() {
        return "DeleteWallet{" +
                "id='" + id + '\'' +
                ", userId='" + userId + '\'' +
                ", walletId='" + walletId + '\'' +
                '}';
    }
}