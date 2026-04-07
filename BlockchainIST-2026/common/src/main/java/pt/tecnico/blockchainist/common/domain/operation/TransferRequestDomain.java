package pt.tecnico.blockchainist.common.domain.operation;

public class TransferRequestDomain extends OperationDomain {
    private String id;
    private String srcUserId;
    private String srcWalletId;
    private String dstWalletId;
    private long value;

    public TransferRequestDomain(String id, String srcUserId, String srcWalletId, String dstWalletId, long value) {
        this.id = id;
        this.srcUserId = srcUserId;
        this.srcWalletId = srcWalletId;
        this.dstWalletId = dstWalletId;
        this.value = value;
    }

    public String getId() {
        return id;
    }

    public String getSrcUserId() {
        return srcUserId;
    }

    public String getSrcWalletId() {
        return srcWalletId;
    }

    public String getDstWalletId() {
        return dstWalletId;
    }

    public long getValue() {
        return value;
    }

    @Override
    public String toString() {
        return "Transfer{" +
                "id='" + id + '\'' +
                ", srcUserId='" + srcUserId + '\'' +
                ", srcWalletId='" + srcWalletId + '\'' +
                ", dstWalletId='" + dstWalletId + '\'' +
                ", value=" + value +
                '}';
    }
}
