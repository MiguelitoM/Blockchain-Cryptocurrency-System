package pt.tecnico.blockchainist.common.domain;

public class ReadBalanceRequestDomain {
    private final String walletId;

    public ReadBalanceRequestDomain(String walletId) {
        this.walletId = walletId;
    }

    public String getWalletId() {
        return walletId;
    }
}
