# Máquina de Turing em Java

<p align="center"><a href="README.md"><img src="docs/lang-en-pt.svg" alt="English" width="160"></a> <a href="README.pt-BR.md"><img src="docs/lang-pt-pt.svg" alt="Português (Brasil)" width="160"></a></p>

O projeto implementa um interpretador de máquinas de Turing. Em vez de escrever um método Java para cada algoritmo, definimos as regras da máquina em um arquivo de texto. O motor permanece o mesmo, independentemente do problema que a máquina deve resolver.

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

O HashMap associa cada chave a uma lista de regras. Uma lista permite representar alternativas não determinísticas. Para várias fitas, a leitura é realizada antes das escritas, garantindo que a escolha da regra considere a configuração anterior completa.

![Execução de uma transição](docs/tape-transition-pt.svg)

O diagrama representa a passagem da quinta para a sexta transição. A máquina está no estado carry, lê 1 no endereço 3, consulta a regra correspondente, escreve 0 e desloca o cabeçote ao endereço 2. O estado continua sendo carry porque a propagação ainda não terminou.

O método Machine.step registra os símbolos anteriores e os movimentos antes de modificar a fita. Após escrever e mover todos os cabeçotes, atualiza o estado e o contador.

## Por que a fita não é um array?

Uma fita teoricamente ilimitada não cabe em um array de tamanho fixo. Além disso, o cabeçote pode atravessar o endereço zero e visitar posições negativas.

A implementação usa um TreeMap com endereços do tipo long. Somente células não vazias são armazenadas:

```text
Endereço     -3   -2   -1    0    1    2    3
Símbolo       _    A    _    1    0    _    B

Entradas armazenadas: {-2: A, 0: 1, 1: 0, 3: B}
```

Uma leitura de endereço ausente retorna branco. Escrever branco remove a entrada. Mover o cabeçote altera apenas seu endereço; não é necessário reservar uma célula nova.

Com n células armazenadas, a leitura ou escrita custa O(log n). Para k fitas de tamanho comparável, as operações de fita de uma transição custam O(k log n). Essa análise não inclui a renderização, a consulta da regra ou a alocação do histórico.

O espaço de endereçamento é finito na implementação, pois long possui limites. A fita é uma aproximação computacional da fita matemática.

## Como desfazer uma operação sem copiar toda a memória

O histórico guarda o estado anterior, os símbolos sobrescritos e as direções de movimento. Para desfazer a transição ilustrada, o cabeçote retorna do endereço 2 ao endereço 3, restaura o símbolo 1 e recupera o estado carry.

Assim, cada transição determinística armazena apenas os dados necessários para sua reversão. O custo é o crescimento do histórico conforme o número de operações executadas.

## Execução não determinística

Quando uma chave possui mais de uma regra, o motor pode explorar as alternativas em largura (BFS).

```text
Configuração inicial
       /       \\
    regra A    regra B
       |       /     \\
   rejeição  aceita  pendente
```

Cada ramo recebe uma cópia independente das fitas. Uma escrita no ramo A não altera a memória do ramo B. A busca em largura permite encontrar um caminho de aceitação de profundidade finita quando o orçamento de expansão é suficiente.

O problema é o crescimento da fronteira: com b alternativas por configuração e profundidade d, o número de configurações pode crescer na ordem de O(b^d). O limite de expansão evita uma busca ilimitada, mas não demonstra que a máquina nunca terminará.

## Compilação e execução

Requisitos: JDK 21 e Maven.

```sh
mvn clean verify
java -jar target/engine.jar examples/increment.tm 1011 100
```

Resultado esperado, deduzido da tabela de execução:

```text
ACCEPTED steps=8 state=accept
tape 0: 1100 head=1
```

O último argumento limita a quantidade de transições. Acrescente search para selecionar a busca não determinística.

| Arquivo | Responsabilidade |
| :--- | :--- |
| [Engine.java](src/main/java/turing/Engine.java) | Fita, transições, estados, reversão e busca |
| [Main.java](src/main/java/turing/Main.java) | Parser e interface de linha de comando |
| [EngineTest.java](src/test/java/turing/EngineTest.java) | Testes de incremento, reversão, limites, ramificação e múltiplas fitas |

## Limitações da versão atual

O motor interpreta tabelas configuráveis, mas ainda não implementa uma máquina universal formalmente codificada em sua própria fita. O alfabeto é implícito; o parser valida a quantidade de símbolos por fita, não um alfabeto declarado separadamente.

A API REST, o debugger gráfico e os benchmarks ainda não estão disponíveis. Os testes JUnit foram escritos, mas sua execução ainda não foi verificada. Os exemplos desta documentação são deduções das regras, não capturas de uma execução real.

O problema da parada não é resolvido por um limite de execução. LIMIT significa apenas que o orçamento fornecido foi atingido.

## Estados de término e diagnóstico

ACCEPTED e REJECTED são estados terminais definidos pela máquina. UNDEFINED significa que o par estado/símbolos não encontrou uma regra; não é necessariamente uma rejeição formal. LIMIT é devolvido pelo método run quando o orçamento acaba, sem transformar o estado interno RUNNING em um estado terminal. Isso permite continuar a execução em outra chamada.

A busca não determinística utiliza outro orçamento: conta configurações retiradas da fila, não transições de um único ramo. Portanto, esses dois limites não devem ser comparados diretamente.
