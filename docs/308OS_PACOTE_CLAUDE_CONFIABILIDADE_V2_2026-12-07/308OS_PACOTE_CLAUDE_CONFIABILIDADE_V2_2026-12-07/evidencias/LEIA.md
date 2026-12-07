# Evidência da revisão, sem carro

Base: `217f1d7076547bdbd39627090b6eeed24275be79`. Os dados são **sintéticos**. Estes programas exploratórios imprimem o comportamento do snapshot; não são testes de aceite do produto. Exit code zero significa execução concluída, inclusive quando a saída demonstra um defeito.

## Executar novamente

Pré-requisitos: cópia local do repositório no commit indicado; Python3; Java 17+ com módulo `jdk.compiler`. Nada usa ADB ou acessa a central. Os fontes reais são lidos diretamente do repositório; classes compiladas ficam em diretório temporário. Os arquivos do pacote não incluem classes de produção copiadas nem APKs.

```text
python evidencias/reproduzir_python.py --repo CAMINHO_DO_308OS
python evidencias/reproduzir_jvm.py --repo CAMINHO_DO_308OS --java CAMINHO_DO_JDK/bin/java
```

No Windows, use `java.exe` e coloque caminhos com espaços entre aspas. Os comandos partem da raiz deste pacote. `--output CAMINHO` é opcional e grava a nova saída; não sobrescrever a evidência original por acidente. Na revisão, os probes JVM rodaram em Java21, com fonte/alvo Java8. Isso não valida o runtime API25. Se o HEAD atual mudou interfaces, adapte os probes explicitamente ou transforme os casos em regressões do projeto; não altere a aplicação para fazer um harness antigo compilar.

## O que existe aqui

| Arquivo | Conteúdo e limite |
|---|---|
| `RESULTADO_PYTHON.json` | Dois contraexemplos CAN e três OBD; `original_simulated_field=false` é a saída incorreta do avaliador, não a proveniência destes dados |
| `RESULTADO_JVM.txt` | Três casos de viagens, cancelamento OBD com close bloqueante e quatro observações AA/EQ |
| `reproduzir_python.py` | Cria entradas sintéticas e usa os avaliadores reais |
| `reproduzir_jvm.py` | Compila classes reais selecionadas e executa três harnesses |
| `jvm/TripAudit.java` | Modelos de viagem em memória, nunca inseridos no banco real |
| `jvm/TimedConnectReview.java` | Closeable/threads controlados por latches; não abre Bluetooth |
| `jvm/AaReview.java` e `jvm/stubs/` | Motor/scheduler/armazenamento falsos e classes de produção; não executam Binder/USB/AudioTrack reais |
| `REVISAO_DO_PACOTE.md` | Revisões independentes das instruções e ajustes incorporados |

O caso de ré reproduz no motor falso o reset de máscara observado em `AaEngineService.onEnded`. O relógio de chamada é controlado. EQ usa armazenamento falso para exercer falha e persistência. Os casos PCM, callback de geração antiga, SQLite/API25 e algumas janelas de fechamento são tarefas novas de regressão, não resultados já obtidos por estes harnesses.

O CSV sintético de TripAudit tem campos auxiliares sem configuração de UI (por exemplo origem de preço e motivo de fim). Esses defaults não são o achado; os casos exercitam explicitamente cobertura, custo/resumo e distância/velocidade. O arquivo inteiro está identificado como sintético, ainda que um campo padrão do objeto apareça como `auto`.
