# Máquina de Turing em Java

<p align="center"><a href="README.md"><img src="docs/lang-en-pt.svg" alt="English" width="160"></a> <a href="README.pt-BR.md"><img src="docs/lang-pt-pt.svg" alt="Português (Brasil)" width="160"></a></p>

`Java 21` · `Web Lab + Swing` · `Teoria da Computação` · `v0.6.0`

[![Java engine CI](https://github.com/itsMiguelMatos/java-turing-machine-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/itsMiguelMatos/java-turing-machine-engine/actions/workflows/ci.yml)

O projeto implementa um interpretador de máquinas de Turing. Em vez de escrever um método Java para cada algoritmo, definimos as regras da máquina em um arquivo de texto. O motor permanece o mesmo, independentemente do problema que a máquina deve resolver.

## Laboratório interativo

**Windows x64** · [Baixar o pacote portátil com Java](https://github.com/itsMiguelMatos/java-turing-machine-engine/releases/latest). Extraia tudo, abra **INICIAR.bat** e mantenha o terminal aberto. O laboratório abre no navegador padrão, em 127.0.0.1, sem depender de internet. Se necessário, copie o endereço impresso. Encerre com Ctrl+C.

A fita é bilateral. A janela acompanha o cabeçote e a linha abaixo mostra o trecho entre as células não brancas extremas. Experimente incrementar `111`. Ao propagar o vai-um, a máquina escreve na posição −1 e termina com `1000`. Com entrada `1011`, o resultado é `1100` em oito transições.

O Java calcula a trajetória e o navegador reproduz as transições e desfaz alterações. O laboratório web aceita até oito fitas, 256 símbolos de entrada e 100.000 transições por sessão. Ao atingir o orçamento, o botão + 5 000 estende o limite sem apagar a execução. A fita continua bilateral. O áudio mecânico é sintetizado na hora, sincronizado às transições e tem volume ajustável. O diário exibe os últimos 300 eventos filtrados. Nas bifurcações, escolha uma regra e avance manualmente. A BFS procura o menor caminho de aceitação a partir da entrada inicial, com limites de exploração independentes. A comparação usa apenas o incremento binário em faixa compatível com a CPU didática.

O modelo usa fita ilimitada nos dois sentidos. A implementação usa endereços `long` e memória finita. Atingir o orçamento não implica rejeição nem prova que a execução jamais termina. Trata-se de um interpretador de tabelas, sem reivindicar a construção de uma máquina universal codificada na própria fita.

## Definição formal e comparação

Q é obtido dos estados inicial, terminais e extremos das transições. `sigma` declara Σ, `gamma` declara Γ. O branco `_` deve pertencer a Γ e não pode pertencer a Σ. O motor exige Σ contido em Γ, valida leitura, escrita e entrada, e preserva o alfabeto na identificação de checkpoints. Exemplo:

```text
tapes 1
sigma 01
gamma 01_
start q0
accept accept
reject reject
q0 0 accept 1 S
q0 1 accept 0 S
```

S mantém o cabeçote imóvel. As regras podem ser parciais e, se houver alternativas para uma leitura, não determinísticas. O modelo de múltiplas fitas lê e escreve um vetor por transição. Busca limitada não decide o problema da parada. Os resultados do comparador são EQUIVALENT, DIFFERENT ou INCONCLUSIVE. A equivalência refere-se ao resultado da entrada testada, não à equivalência geral de programas. As contagens de instruções e transições não são medidas de velocidade.

## Execute em segundos

[**Baixar a versão mais recente**](https://github.com/itsMiguelMatos/java-turing-machine-engine/releases) · [Código-fonte ZIP](https://github.com/itsMiguelMatos/java-turing-machine-engine/archive/refs/heads/main.zip)

| Distribuição | Como abrir | Requisitos |
| --- | --- | --- |
| Windows x64 portátil | Extraia o ZIP e clique duas vezes em `INICIAR.bat` | Windows x64; Java incluído |
| Pacote Java 21 | Extraia o ZIP e clique em `INICIAR.bat` | Java 21 |
| Código-fonte | Extraia e clique em `INICIAR.bat`, que compila se necessário | JDK 21; Maven opcional |

No Linux/macOS, abra o terminal na pasta extraída do pacote Java e execute `java -jar engine.jar lab`. Use `menu` no lugar de `lab` para o terminal interativo. No Windows, clique duas vezes em `TERMINAL.bat` para abrir o mesmo menu. Mantenha a pasta `examples/` junto ao JAR.

O workflow de distribuição gera e valida os dois pacotes no Windows e publica uma versão no GitHub Releases após um build bem-sucedido. O pacote portátil contém um runtime Temurin reduzido e um launcher sem assinatura digital; não é um instalador. As releases incluem checksums SHA-256.

### Depurador Swing · `java -jar engine.jar gui`

O debugger gráfico utiliza **o próprio motor Java**, sem uma animação independente:

- Selecione um experimento ou abra uma definição local `.tm`.
- Ajuste a entrada e o orçamento, depois clique em Reset / load.
- Execute, pause, avance uma transição ou desfaça passos; controle a velocidade.
- Inspecione o cabeçote, endereços da fita, estado, transições e células ocupadas.
- Selecione regras em bifurcações e execute uma busca BFS limitada a partir da configuração inicial, sem alterar o cursor do debugger.
- Compare o incremento binário com o processador de programa armazenado independente. As contagens pertencem a modelos distintos e não são benchmarks de velocidade.

O laboratório limita a entrada a 256 símbolos, definições a 64 KiB, até 8 fitas e 10.000 transições interativas. A BFS tem limites próprios. A CLI e a API continuam disponíveis para experimentos maiores.

Para desenvolvedores no Windows, `COMPILAR.bat` gera `target/engine.jar` com JDK 21; `VALIDAR.bat` também executa a suíte de regressão independente. O Maven continua disponível para o build completo.

## O que acontece durante uma computação?

Uma máquina de Turing possui uma fita dividida em células, um cabeçote que lê e escreve símbolos e um controle finito que determina qual regra será aplicada. O estado não representa necessariamente uma posição da fita: ele guarda a etapa lógica da computação.

Considere a operação de somar uma unidade ao número binário 1011. Não utilizamos a operação de soma do Java. A máquina percorre a fita até encontrar um branco e retorna propagando o carry.

O arquivo [increment.tm](examples/increment.tm) contém as seguintes regras:

```text
q0      0    q0      0    R
q0      1    q0      1    R
q0      _    carry   _    L
carry   1    carry   0    L
carry   0    accept  1    S
carry   _    accept  1    S
```

Cada linha contém o estado atual, o símbolo lido, o próximo estado, o símbolo a escrever e o movimento. R indica direita, L indica esquerda e S mantém o cabeçote parado. O sublinhado representa uma célula em branco.

| Transições realizadas | Estado | Endereço do cabeçote | Fita |
| ---: | :--- | ---: | :---: |
| 0 | q0 | 0 | 1011 |
| 1 | q0 | 1 | 1011 |
| 2 | q0 | 2 | 1011 |
| 3 | q0 | 3 | 1011 |
| 4 | q0 | 4 | 1011 |
| 5 | carry | 3 | 1011 |
| 6 | carry | 2 | 1010 |
| 7 | carry | 1 | 1000 |
| 8 | accept | 1 | 1100 |

A fita contém símbolos, não um inteiro armazenado em uma variável. A interpretação numérica é nossa. Para a máquina, o resultado 1100 é consequência exclusiva das regras acima.

## Da definição matemática à implementação

A definição convencional de uma máquina determinística é:

$$
M=(Q,\Sigma,\Gamma,\delta,q_0,q_a,q_r)
$$

Q representa os estados, Σ o alfabeto de entrada e Γ o alfabeto da fita. Os estados inicial, de aceitação e de rejeição são q₀, qₐ e qᵣ.

A função de transição relaciona o estado e o símbolo lido à próxima operação:

$$
\delta(q,a)=(q',b,d)
$$

Em [Engine.java](src/main/java/turing/Engine.java), essa relação é representada pelos records Key e Rule. A chave contém o estado e a lista de símbolos lidos. A regra contém o próximo estado, os símbolos a escrever e os movimentos.

A definição imutável associa cada chave a uma lista de regras. Durante a execução, o compilador converte estados em identificadores numéricos e consulta vetores primitivos de símbolos. Uma lista permite representar alternativas não determinísticas. Para várias fitas, a leitura é realizada antes das escritas, garantindo que a escolha da regra considere a configuração anterior completa.

![Execução de uma transição](docs/tape-transition-pt.svg)

O diagrama representa a passagem da quinta para a sexta transição. A máquina está no estado carry, lê 1 no endereço 3, consulta a regra correspondente, escreve 0 e desloca o cabeçote ao endereço 2. O estado continua sendo carry porque a propagação ainda não terminou.

O método Machine.step, quando o histórico está habilitado, registra os símbolos anteriores e os movimentos antes de modificar a fita. Após escrever e mover todos os cabeçotes, atualiza o estado e o contador.

## Por que a fita não é um array?

Uma fita teoricamente ilimitada não cabe em um array de tamanho fixo. Além disso, o cabeçote pode atravessar o endereço zero e visitar posições negativas.

A fita mutável indexa páginas alocadas de 256 células por endereços do tipo long. Páginas esparsas usam offsets ordenados; páginas mais ocupadas passam a usar arrays densos e voltam ao modo esparso quando a ocupação cai. A busca continua usando a árvore AVL persistente.

```text
Endereço     -3   -2   -1    0    1    2    3
Símbolo       _    A    _    1    0    _    B

Entradas armazenadas: {-2: A, 0: 1, 1: 0, 3: B}
```

Uma leitura de endereço ausente retorna branco. Escrever branco remove a entrada. Mover o cabeçote altera apenas seu endereço; não é necessário reservar uma célula nova.

Com p páginas alocadas, a leitura ou escrita custa O(log(p + 1)) na indexação de páginas, além de trabalho limitado dentro de uma página de 256 células. Para k fitas comparáveis, as operações de memória custam O(k log(p + 1)), mais o trabalho interno limitado. Essa análise não inclui a renderização, a consulta da regra ou a alocação do histórico.

O espaço de endereçamento é finito na implementação, pois long possui limites. A fita é uma aproximação computacional da fita matemática.

## Como desfazer uma operação sem copiar toda a memória

O histórico guarda o estado anterior, os símbolos sobrescritos e as direções de movimento. Para desfazer a transição ilustrada, o cabeçote retorna do endereço 2 ao endereço 3, restaura o símbolo 1 e recupera o estado carry.

Assim, cada transição determinística armazena apenas os dados necessários para sua reversão. O histórico padrão cresce conforme as operações executadas, mas agora pode ser limitado aos N passos mais recentes ou desativado em execuções longas.

## Execução não determinística

Quando uma chave possui mais de uma regra, o motor pode explorar as alternativas em largura (BFS).

```text
Configuração inicial
       /       \\
    regra A    regra B
       |       /     \\
   rejeição  aceita  pendente
```

Cada ramo usa snapshots imutáveis. O conteúdo das fitas usa uma árvore AVL persistente: subárvores não modificadas são compartilhadas e cada escrita cria apenas O(log n) novos nós, para n células ocupadas. A deduplicação considera o estado, as posições de todos os cabeçotes e o conteúdo exato das fitas. A busca em largura encontra um caminho de aceitação mais curto quando os orçamentos são suficientes.

O problema é o crescimento da fronteira: com b alternativas por configuração e profundidade d, o número de configurações pode crescer na ordem de O(b^d). Os limites de expansão, descoberta e tentativas de transição restringem as configurações retiradas da fila, armazenadas e as alternativas examinadas, respectivamente. Ao esgotar completamente o grafo, o algoritmo de Kahn distingue ciclos reais de convergências de ramos. O caminho de aceitação é reconstruído e pode ser desfeito passo a passo.

## Compilação e execução

Requisitos: JDK 21 e Maven.

```sh
mvn clean verify
java -jar target/engine.jar examples/increment.tm 1011 100
```

Resultado verificado:

```text
ACCEPTED steps=8 state=accept
tape 0: 1100 head=1
```

O último argumento limita a quantidade de transições. Também é possível:

```sh
# Visualizar cada transição.
java -jar target/engine.jar examples/increment.tm 1011 100 trace

# Explorar até 100 configurações, armazenando até 500 e examinando até 2.000 regras.
java -jar target/engine.jar examples/branching.tm "" 100 search 500 2000

# Executar com limite de células ocupadas em todas as fitas.
java -jar target/engine.jar examples/copy.tm 1011 100 bounded 8

# Analisar a estrutura da máquina sem executá-la.
java -jar target/engine.jar analyze examples/palindrome.tm
```

| Exemplo | Finalidade | Entrada |
| :--- | :--- | :--- |
| [increment.tm](examples/increment.tm) | Incremento binário | `1011` → `1100` |
| [copy.tm](examples/copy.tm) | Cópia em duas fitas | `101` |
| [palindrome.tm](examples/palindrome.tm) | Reconhecimento de palíndromos binários | `1001` |
| [branching.tm](examples/branching.tm) | Aceitação apesar de um ramo cíclico | vazia |
| [convergence.tm](examples/convergence.tm) | Ramos que convergem sem ciclo | vazia |
| [loop.tm](examples/loop.tm) | Ciclo real de configurações | vazia |

### Uso como biblioteca

```java
var definition = ProgramParser.parse(Files.readAllLines(Path.of("examples/increment.tm")));
var machine = new Engine.Machine(definition, "1011", 32); // histórico de 32 passos
machine.step(0);
machine.lastTransition().ifPresent(System.out::println);
machine.undo();
machine.run(100);
System.out.println(machine.tape(0).contents());

var report = Engine.search(definition, "1011", new Engine.SearchOptions(100, 500, 2000));
System.out.println(report.reason());
System.out.println(report.path());
System.out.println(report.transitionsExamined());

var bounded = new Engine.Machine(definition, "1011", 32);
var run = bounded.runBounded(new Engine.RunOptions(100, 8));
System.out.println(run.reason());
```

### Depurador Swing · `java -jar engine.jar gui`s

```sh
# Construção paralela de sucessores, preservando a ordem e os orçamentos da BFS
java -jar target/engine.jar examples/branching.tm "" 100 parallel-search 500 2000 4

# Salvar após três transições e continuar em outro processo
java -jar target/engine.jar checkpoint examples/increment.tm 1011 3 salvo.tmcp
java -jar target/engine.jar resume examples/increment.tm salvo.tmcp 100

# Executar a ISA didática e comparar o incremento binário
java -jar target/engine.jar vm examples/increment.vm
java -jar target/engine.jar compare-increment examples/increment.tm 1011 100
```

A VM inspirada em Von Neumann tem palavras de 64 bits, acumulador, contador de programa
e memória compartilhada entre código e dados. Sua ISA é autoral e didática. A comparação
valida o resultado numérico de um incremento binário numa faixa limitada, não traduz
programas arbitrários nem equipara o custo de cada instrução ao de uma transição de Turing.

Os checkpoints em disco têm formato versionado e checksum SHA-256, ligado à definição da
máquina por uma impressão digital canônica. O histórico de undo e a depuração não são
gravados. A API permite configurar limites de bytes do arquivo e células carregadas.
Na busca paralela, somente sucessores irmãos são calculados em lotes; o coordenador
preserva a ordem, as métricas e o caminho da BFS sequencial. Ramos estreitos podem não
se beneficiar da sobrecarga de threads.

```java
var compiled = CompiledProgram.compile(definition);
var machine = compiled.newMachine("1011", 0);
machine.run(3);
CheckpointIO.save(Path.of("salvo.tmcp"), machine.checkpoint());
var restored = Engine.Machine.resume(CheckpointIO.load(Path.of("salvo.tmcp"), definition), 0);
var parallel = Engine.searchParallel(definition, "1011",
        new Engine.SearchOptions(100, 500, 2000), 4);
```

[Especificação das novas arquiteturas, formato binário e benchmarks](docs/ARCHITECTURE.md).

### Testes e desempenho

O comando `mvn clean verify` executa o JUnit, incluindo a suíte ampliada de regressão.
Sem Maven, em um JDK 21, use `bash scripts/verify.sh` (Linux, macOS ou Git Bash).
O script compila o motor com avisos estritos e executa verificações determinísticas,
aleatórias e exaustivas. A suíte independente passou por 142.382 verificações no ambiente de desenvolvimento; a execução Maven/JUnit fica a cargo do CI.

Após compilar com Maven, execute o benchmark local:

```sh
java -cp "target/classes:target/test-classes" turing.EngineBenchmark 100000
```

No Windows, substitua os dois-pontos por ponto e vírgula no classpath. O benchmark aquece cada carga de trabalho e apresenta a mediana de cinco amostras. Não substitui o JMH nem promete o mesmo desempenho em todos os ambientes.

Para isolar a busca que grava uma nova célula por configuração:

```sh
java -Xms128m -Xmx512m -cp "target/classes:target/test-classes" turing.SearchWriteBenchmark 1500
```

Consulte o [benchmark comparativo da AVL persistente](docs/ENGINE.md#write-heavy-search-benchmark) e os [resultados locais da versão 0.3](docs/ARCHITECTURE.md#local-smoke-timings).

O perfil opcional JMH oferece benchmarks com forks e medição de alocações:

```sh
mvn -Pjmh -DskipTests package
java -jar target/engine-benchmarks.jar -prof gc
```

A métrica JMH é lotes por segundo (cada lote executa o número de transições parametrizado).
O motor normal não depende das bibliotecas JMH.

| Arquivo | Responsabilidade |
| :--- | :--- |
| [Engine.java](src/main/java/turing/Engine.java) | Fita, transições, estados, reversão e busca |
| [CompiledProgram.java](src/main/java/turing/CompiledProgram.java) | Estados numéricos e vetores de leitura sem alocação de chaves |
| [PagedCells.java](src/main/java/turing/PagedCells.java) | Páginas de memória adaptativas |
| [CheckpointIO.java](src/main/java/turing/CheckpointIO.java) | Checkpoints versionados e carregamento limitado |
| [StoredProgramMachine.java](src/main/java/turing/StoredProgramMachine.java) | CPU independente de programa armazenado |
| [PersistentCells.java](src/main/java/turing/PersistentCells.java) | Árvore AVL esparsa persistente e compartilhamento estrutural |
| [ConfigurationSearch.java](src/main/java/turing/ConfigurationSearch.java) | Grafo de configurações, BFS, ciclos e reconstrução |
| [ProgramParser.java](src/main/java/turing/ProgramParser.java) | Parser com diagnóstico por linha |
| [ProgramAnalysis.java](src/main/java/turing/ProgramAnalysis.java) | Análise estrutural da máquina |
| [Main.java](src/main/java/turing/Main.java) | Interface de linha de comando |
| [RegressionSuite.java](src/test/java/turing/RegressionSuite.java) | Verificações independentes de Maven |
| [EngineBenchmark.java](src/test/java/turing/EngineBenchmark.java) | Benchmark reproduzível de exploração |

Veja a [documentação técnica](docs/ENGINE.md) (em inglês) para detalhes de arquitetura, complexidade e garantias.

## Limitações da versão atual

O motor interpreta tabelas configuráveis, mas ainda não implementa uma máquina universal formalmente codificada em sua própria fita. Os arquivos com as diretivas `sigma` e `gamma` têm alfabetos validados pelo motor. Arquivos antigos sem essas diretivas seguem em modo legado.

Não há API REST. O debugger gráfico e o comando trace utilizam o mesmo motor; o laboratório gráfico tem limites voltados a demonstração e ensino. O benchmark local mede cargas específicas, sem afirmar ganhos universais de desempenho.

O problema da parada não é resolvido por um limite de execução. LIMIT significa apenas que o orçamento fornecido foi atingido.

## Estados de término e diagnóstico

ACCEPTED e REJECTED são estados terminais definidos pela máquina. UNDEFINED significa que o par estado/símbolos não encontrou uma regra; não é necessariamente uma rejeição formal. LIMIT é devolvido pelo método run quando o orçamento acaba, sem transformar o estado interno RUNNING em um estado terminal. Isso permite continuar a execução em outra chamada.

A busca não determinística conta configurações retiradas da fila e informa separadamente configurações descobertas e o tamanho máximo da fronteira. A API Java anterior mantém o orçamento de expansão; a sobrecarga detalhada recebe até três limites. O construtor SearchOptions de dois argumentos conserva o orçamento ilimitado de tentativas de regras. No terminal, o padrão de descoberta é max(1024, 4 × limite de expansão), limitado ao Integer.MAX_VALUE, e o padrão de tentativas de transição é max(1024, 64 × limite de expansão). Cada alternativa examinada conta, mesmo se converge para uma configuração conhecida ou é descartada. Uma busca truncada pode retornar TRANSITION_LIMIT antes de retirar uma configuração aceitante da fila.

A execução determinística `runBounded` adiciona um teto de células ocupadas em todas as fitas, incluindo a entrada. CELL_LIMIT ocorre antes de aplicar uma transição que excederia esse teto; a máquina permanece retomável. Transferências entre fitas são verificadas pela variação líquida de ocupação. Nenhum desses limites garante um teto de bytes da heap: a alocação inicial e o histórico de reversão têm custos separados.

Configuração repetida não é, por si só, comprovante de ciclo. Grafos acíclicos completamente explorados e sem aceitação retornam REJECTED / EXHAUSTED. Grafos completos com ciclo retornam LIMIT / REACHABLE_CYCLE. Buscas truncadas informam limites de recursos. Ramos sem regra são becos sem saída não aceitantes. O limite de descoberta restringe configurações, **não bytes de memória**.
