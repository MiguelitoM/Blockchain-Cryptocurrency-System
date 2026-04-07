# Permissioned Blockchain System

## Overview

This project implements a **permissioned blockchain system** inspired by Hyperledger Fabric, developed for the Distributed Systems course at Instituto Superior Técnico.

The system supports a simple cryptocurrency application built on top of a replicated blockchain, ensuring consistency through ordered transaction execution.

## Architecture

The system is composed of three main components:

- **Client**
  - Issues commands from the terminal
  - Sends requests to blockchain nodes using gRPC
  - Displays results to the user

- **Nodes (Fabric Peers)**
  - Maintain a local copy of the blockchain and application state
  - Receive client requests
  - Submit transactions to the sequencer
  - Execute transactions after ordering

- **Sequencer**
  - Provides total order of transactions
  - Groups transactions into blocks
  - Distributes ordered blocks to nodes

The system follows an **order-execute model**:
1. Transactions are ordered by the sequencer
2. Nodes execute transactions locally
3. State is updated consistently across replicas

## Application Model

A simple cryptocurrency is implemented on top of the blockchain.

### Supported operations:
- Create wallet
- Delete wallet
- Get balance
- Transfer funds
- Query blockchain state

The system guarantees:
- no negative balances
- consistent global state across nodes
- linearizability of operations

## Communication

- All interactions are implemented using **gRPC**
- Clients communicate with nodes
- Nodes communicate with the sequencer
- Protocols are defined using **Protocol Buffers**

## Key Features

- Permissioned blockchain (known participants)
- Total order broadcast via sequencer
- Block-based transaction grouping
- Replicated state across nodes
- Fault tolerance (node failover and recovery)
- Non-blocking client operations
- Digital signatures for integrity

## Implementation

- Language: Java
- Build tool: Maven
- Communication: gRPC
- Data serialization: Protocol Buffers

## Execution

### Start the sequencer

```bash
mvn exec:java -Dexec.args="3001"
```

### Start a node

```bash
mvn exec:java -Dexec.args="2001 OrgA localhost:3001"
```

### Start a client

```bash
mvn exec:java -Dexec.args="localhost:2001:OrgA"
```

## Usage

- `C` → create wallet  
- `T` → transfer  
- `S` → get balance  
- `B` → show blockchain  

Each command is sent to a selected node and executed after ordering.

Example commands:

```text
C Alice wallet1 0 0
T Alice wallet1 wallet2 10 0 0
S wallet1 0 0
B
```