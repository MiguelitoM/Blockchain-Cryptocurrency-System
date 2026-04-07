# DOCUMENTO QUE ACOMPANHA A 2ª ENTREGA DO PROJETO DE SD

1) Quais dos seguintes requisitos foram corretamente resolvidos?
Abaixo de cada requisito, respondam: "Sim" ou "Não" ou "Sim mas com erros: [enumerar sucintamente os erros]"

- Estender o sistema para permitir nós replicados Sim

- Difusão baseada em blocos (e não transações individuais) Sim

- Variantes não-bloqueantes dos comandos Sim

- Funcionalidade de atrasar, no nó, a execução de cada pedido Sim

- Suporte ao lançamento de novos nós a qualquer ponto no tempo Sim

- Tolerância a falhas silenciosas dos nós Sim


2) Descrevam sucintamente as principais alterações que o grupo aplicou a cada componente indicada abaixo (máx. 800 palavras)
Idealmente, componham uma lista de itens (cada um iniciado por um hífen, tal como a listagem dos requisitos apresentada acima).
Refiram ainda se houve alterações aos argumentos de linha de comando dos executáveis, quais foram e qual a sua justificação.

Aos .proto:
Os ficheiros .proto foram alterados de forma a refletir a evolução do sistema de uma lógica centrada em transações individuais para uma lógica baseada em blocos. Em primeiro lugar, Transaction foi alargado com um campo id, correspondente a um identificador único da transação. Para além disso, foi introduzida a mensagem Block, contendo o número do bloco e a lista de transações que o compõem. Em coerência com esta alteração, a operação GetBlockchainState passou a devolver uma lista de blocos, em vez de transações e o sequenciador passou também a devolver aos nós blocos por ordem.

Ao programa do Cliente:
A operação de leitura do estado da blockchain passou a interpretar a resposta do nó como uma lista de blocos, em vez de transações. Adicionalmente, foi acresentado suporte para envio de metadados gRPC associados aos pedidos dirigidos ao nó, nomeadamento um valor de atraso artificial. Além disso, se o cliente suspeitar alguma falha silenciosa no seu nó (atraso a receber a resposta devido a ligação fraca, por exemplo), liga-se a outro nó e tenta outra vez aplicar a transação.

Ao programa do Nó:
A principal mudança consistiu na substituição do modelo anterior, em que o nó recebia e aplicava transações individualmente, por um modelo em que são obtidos blocos do sequenciador e aplicados ao estado local. Para isso, foi criada uma thread dedicada à receção contínua de blocos, que solicita ao sequenciador os blocos por ordem crescente e os aplica assim que ficam disponíveis. O estado interno do nó passou a representar a blockchain como uma sequência de blocos. Quando o nó recebe um pedido de transação proveniente de um cliente, cria a transação, submete-a ao sequenciador e fica à espera, de forma passiva, até essa transação reaparecer integrada num bloco e ser aplicada ao estado. Só nesse momento é enviada a resosta final ao cliente. Adicionalmente, foi desenvolvido um ServerInterceptor para ler, a partir dos metadados gRPC, o atraso artificial associado a um pedido que o nó passou a aplicar antes de executar cada operação.

Ao programa do Sequenciador:

O programa do sequenciador foi adaptado para assumir a responsabilidade de agrupar e ordenar transações em blocos e distribuí-los aos nós. Sempre que uma nova transação é recebida, esta é adicionada a uma lista de transações pendentes e recebe um número de sequência global. A criação de blocos passou então a obedecer a duas condições parametrizáveis: um bloco é fechado quando o número de transações pendentes atinge um limite máximo ou quando expira um temporizador desde a chegada da primeira transação pendente. Para implementar esta segunda condição foi criada uma thread de timeout. Quando um nó pede um bloco ainda inexistente, o sequenciador bloqueia o pedido até o bloco solicitado ser criado. Esta solução permite a implementação de espera passiva por parte da thread responsável por pedir blocos ao sequenciador.

3) Na vossa solução, as transações recebidas pelo sequenciador levam algum identificador?
Se sim, expliquem brevemente o formato e como é gerado o identificador (máx. 100 palavras)

Sim. Cada transação inclui um identificador único que é gerado no cliente, no momento em que o pedido do cliente é transformado numa Transaction, antes de ser enviado ao nó. O objetivo principal deste identificador é permitir detetar retransmissões da mesma transação e evitar que ela seja aplicada mais do que uma vez, por exemplo se o cliente suspeitar que o nó não respondeu corretamente e voltar a enviar o mesmo pedido.

4) Como foi frisado na primeira aula teórica, não é aceitável o uso de GenAI/Code Copilots para gerar código usado diretamente no projeto.
Tendo isto em conta, respondam brevemente às seguintes 3 perguntas:

i) Os membros do grupo conseguem explicar o código submetido se tal for perguntado na discussão do projeto (feita sem recurso a AI)?
Sim. O trabalho foi dividido pelos 3 em nó, cliente e sequenciador, mas todos os membros do grupo entendem e conseguem explicar o código submetido.

ii) Os membros do grupo conseguem defender todas as decisões de desenho e implementação se tal for perguntado na discussão do projeto (feita sem recurso a AI)?
Sim

iii) Usaram alguma(s) ferramenta(s) de AI? Se sim, para que uso?
Sim, para gerar mensagens de commit, fazer testes e debug de erros