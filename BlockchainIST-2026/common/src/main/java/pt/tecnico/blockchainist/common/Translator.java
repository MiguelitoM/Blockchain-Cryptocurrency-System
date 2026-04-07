package pt.tecnico.blockchainist.common;

import pt.tecnico.blockchainist.common.domain.operation.OperationDomain;
import pt.tecnico.blockchainist.common.domain.operation.CreateWalletRequestDomain;
import pt.tecnico.blockchainist.common.domain.operation.DeleteWalletRequestDomain;
import pt.tecnico.blockchainist.common.domain.operation.TransferRequestDomain;
import pt.tecnico.blockchainist.common.domain.TransactionDomain;
import pt.tecnico.blockchainist.common.domain.BlockDomain;
import pt.tecnico.blockchainist.common.domain.GetBlockchainStateRequestDomain;
import pt.tecnico.blockchainist.common.domain.ReadBalanceRequestDomain;

import pt.tecnico.blockchainist.contract.Transaction;
import pt.tecnico.blockchainist.contract.CreateWalletRequest;
import pt.tecnico.blockchainist.contract.DeleteWalletRequest;
import pt.tecnico.blockchainist.contract.TransferRequest;
import pt.tecnico.blockchainist.contract.Block;
import pt.tecnico.blockchainist.contract.GetBlockchainStateRequest;
import pt.tecnico.blockchainist.contract.ReadBalanceRequest;

import java.util.List;
import java.util.ArrayList;

public class Translator {

    public static TransactionDomain translate(Transaction protoTransaction) {
        String id = protoTransaction.getId();
        OperationDomain operation;
        switch (protoTransaction.getOperationCase()) {
            case CREATE_WALLET:
                operation = translate(protoTransaction.getCreateWallet());
                break;
            case DELETE_WALLET:
                operation = translate(protoTransaction.getDeleteWallet());
                break;
            case TRANSFER:
                operation = translate(protoTransaction.getTransfer());
                break;
            default:
                throw new IllegalArgumentException("Invalid transaction type");
        }
        return new TransactionDomain(id, operation);
    }

    public static CreateWalletRequestDomain translate(CreateWalletRequest proto) {
        return new CreateWalletRequestDomain(proto.getId(), proto.getUserId(), proto.getWalletId());
    }

    public static DeleteWalletRequestDomain translate(DeleteWalletRequest proto) {
        return new DeleteWalletRequestDomain(proto.getId(), proto.getUserId(), proto.getWalletId());
    }

    public static TransferRequestDomain translate(TransferRequest proto) {
        return new TransferRequestDomain(proto.getId(), proto.getSrcUserId(), proto.getSrcWalletId(), proto.getDstWalletId(), proto.getValue());
    }

    public static ReadBalanceRequestDomain translate(ReadBalanceRequest proto) {
        return new ReadBalanceRequestDomain(proto.getWalletId());
    }

    public static GetBlockchainStateRequestDomain translate(GetBlockchainStateRequest proto) {
        return new GetBlockchainStateRequestDomain();
    }

    public static Transaction translate(TransactionDomain domainTransaction) {
        Transaction.Builder builder = Transaction.newBuilder().setId(domainTransaction.getId());
        OperationDomain operation = domainTransaction.getOperation();
        
        if (operation instanceof CreateWalletRequestDomain) {
            builder.setCreateWallet(translate((CreateWalletRequestDomain) operation));
        } else if (operation instanceof DeleteWalletRequestDomain) {
            builder.setDeleteWallet(translate((DeleteWalletRequestDomain) operation));
        } else if (operation instanceof TransferRequestDomain) {
            builder.setTransfer(translate((TransferRequestDomain) operation));
        }
        return builder.build();
    }

    public static CreateWalletRequest translate(CreateWalletRequestDomain domain) {
        return CreateWalletRequest.newBuilder()
                .setId(domain.getId())
                .setUserId(domain.getUserId())
                .setWalletId(domain.getWalletId())
                .build();
    }

    public static DeleteWalletRequest translate(DeleteWalletRequestDomain domain) {
        return DeleteWalletRequest.newBuilder()
                .setId(domain.getId())
                .setUserId(domain.getUserId())
                .setWalletId(domain.getWalletId())
                .build();
    }

    public static TransferRequest translate(TransferRequestDomain domain) {
        return TransferRequest.newBuilder()
                .setId(domain.getId())
                .setSrcUserId(domain.getSrcUserId())
                .setSrcWalletId(domain.getSrcWalletId())
                .setDstWalletId(domain.getDstWalletId())
                .setValue(domain.getValue())
                .build();
    }

    public static ReadBalanceRequest translate(ReadBalanceRequestDomain domain) {
        return ReadBalanceRequest.newBuilder()
                .setWalletId(domain.getWalletId())
                .build();
    }

    public static GetBlockchainStateRequest translate(GetBlockchainStateRequestDomain domain) {
        return GetBlockchainStateRequest.newBuilder().build();
    }

    public static BlockDomain translate(Block protoBlock) {
        List<TransactionDomain> transactions = new ArrayList<>();

        for (Transaction tx : protoBlock.getTransactionsList()) {
            transactions.add(translate(tx));
        }

        return new BlockDomain(protoBlock.getBlockNumber(), transactions);
    }

    public static Block translate(BlockDomain domainBlock) {
        Block.Builder builder = Block.newBuilder()
                .setBlockNumber(domainBlock.getBlockNumber());

        for (TransactionDomain tx : domainBlock.getTransactions()) {
            builder.addTransactions(translate(tx));
        }

        return builder.build();
    }
}