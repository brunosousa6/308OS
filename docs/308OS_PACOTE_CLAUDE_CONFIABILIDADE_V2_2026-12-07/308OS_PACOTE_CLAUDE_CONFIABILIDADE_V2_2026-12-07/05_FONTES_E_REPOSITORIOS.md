# Fontes, repositórios e uso delimitado

Consulta em 07/12/2026. Os links de código do projeto fixam a revisão analisada; o Claude deve comparar com o HEAD atual antes de aplicar o pacote. Referência externa esclarece uma API ou um mecanismo, mas não prova que a central NWD implementa o mesmo comportamento.

## 1. Repositório principal: onde o trabalho acontece

**[brunosousa6/308OS](https://github.com/brunosousa6/308OS/tree/217f1d7076547bdbd39627090b6eeed24275be79)** — base `217f1d7076547bdbd39627090b6eeed24275be79`.

| Fonte do snapshot | Uso neste pacote |
|---|---|
| [CLAUDE.md](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/CLAUDE.md) | Regras locais, autonomia, modelos e limites da fase |
| [Diretrizes de execução](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/docs/DIRETRIZES_EXECUCAO_ECONOMIA.md) | Principal/implementadores, economia de contexto e modelos |
| [.claude/skills](https://github.com/brunosousa6/308OS/tree/217f1d7076547bdbd39627090b6eeed24275be79/.claude/skills) e [.claude/agents](https://github.com/brunosousa6/308OS/tree/217f1d7076547bdbd39627090b6eeed24275be79/.claude/agents) | Skills e roles realmente presentes, ferramentas permitidas |
| [CI](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/.github/workflows/ci.yml) e [run 47837712446](https://github.com/brunosousa6/308OS/actions/runs/47837712446) | Alvos de teste/lint/build e resultado da base |
| [NwdCarMerger](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/NwdCarMerger.java), [NwdTripLog](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/NwdTripLog.java) | Proveniência e idade, P2-01/02 |
| [canlat_report](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/tools/canlat_report.py) | Medição por caminho, P2-03 |
| [TimedConnect](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/TimedConnect.java), [provedor OBD](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/Obd2VehicleProvider.java) | Cancelamento, single-flight, coleta e diagnóstico |
| [obd_goals](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/tools/obd_goals.py), [metas OBD](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/docs/plans/OBD01_NOTAS.md) | Critérios provisórios, denominadores e suficiência |
| [MyTrip](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/MyTrip.java), [TripSummaries](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/vehicle/TripSummaries.java) | Cálculo, qualidade e agregação |
| [EmbeddedAaProjection](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/projection/EmbeddedAaProjection.java), [CallStateHub](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/media/CallStateHub.java) | Suspensão desejada, rebind e renovação de chamada |
| [NwdEqReference](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/android/app/src/main/java/br/os308/shell/media/NwdEqReference.java) | Referência persistente e restauração |
| [ADR-018](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md) | Proposta ainda não aprovada, lacunas a corrigir offline |
| [Visita 0.7.0](https://github.com/brunosousa6/308OS/blob/217f1d7076547bdbd39627090b6eeed24275be79/docs/testing/VISITA_ESTABILIZACAO_0.7.0.md) | Base do roteiro que precisa de backup e métricas corrigidos |

O arquivo `03_ACHADOS_E_REPRODUCOES.md` liga cada achado a seu código. O resultado de CI foi consultado; os números de testes locais do fechamento anterior são relato da sessão, não uma nova suíte completa executada nesta revisão.

## 2. Repositórios externos: usar para perguntas específicas

### Open Headunit — A5

**[andreknieriem/open-headunit](https://github.com/andreknieriem/open-headunit/tree/388a2a2f293ba55c98af425cad65dbc198062c99)**, referência consultada `388a2a2f293ba55c98af425cad65dbc198062c99`.

Examinar fluxo de sessão/transporte, áudio e distinção entre leitura do protocolo e apresentação. Comparar somente os trechos pertinentes à versão incorporada no `:aaengine`. Não substituir o módulo inteiro nem transportar códigos de volante/carplay/veículo como se fossem NWD. A correção de encerramento de leitor em sessão do projeto externo é referência de padrão de geração, não prova de que o mesmo defeito específico ocorre no 308OS.

Licença declarada no [LICENSE](https://github.com/andreknieriem/open-headunit/blob/388a2a2f293ba55c98af425cad65dbc198062c99/LICENSE): AGPL v3. Se incorporar código, conservar a procedência e verificar as obrigações existentes do projeto. Usar como leitura de arquitetura não exige trocar dependências.

### PSA-RE — A6, apenas contexto do veículo

**[prototux/PSA-RE](https://github.com/prototux/PSA-RE/tree/67f7581e7622410efdbb29c7eda3b86982b9b450)**, referência consultada `67f7581e7622410efdbb29c7eda3b86982b9b450`.

Consultar arquiteturas, barramentos, nomes de sinais e diferenças entre veículos. Não traduzir um ID CAN diretamente em comando Binder/serial Raise. O adaptador CAN→NWD e o firmware instalado continuam exigindo evidência própria. Licença declarada no [LICENCE](https://github.com/prototux/PSA-RE/blob/67f7581e7622410efdbb29c7eda3b86982b9b450/LICENCE): Apache 2.0; conferir os arquivos específicos antes de incorporar trecho. Não é dependência de runtime deste pacote.

### AOSP da versão alvo — A1/A4/A5

**[aosp-mirror/platform_frameworks_base, android-7.1.1_r1](https://github.com/aosp-mirror/platform_frameworks_base/tree/android-7.1.1_r1)** e [árvore oficial da mesma versão](https://android.googlesource.com/platform/frameworks/base/+/android-7.1.1_r1/).

Usar para resolver dúvidas reais de `SystemClock`, SQLite, áudio e comportamento da API25. Documentação atual pode descrever recursos posteriores; conferir o nível de API antes de implementar. Não modificar framework/ROM nesta etapa. Licenças e notices são por arquivo; preservar atribuição de qualquer código incorporado.

## 3. Documentação técnica primária

| Documento | Decisão que ajuda a fundamentar |
|---|---|
| [Android SystemClock](https://developer.android.com/reference/android/os/SystemClock) | `elapsedRealtime` inclui sono; uptime e `nanoTime` não devem ser confundidos com ele |
| [Android AudioTrack](https://developer.android.com/reference/android/media/AudioTrack) | Pausar, limpar dados enfileirados e voltar a tocar são operações distintas; a política de suspensão precisa persistir |
| [Android audio focus](https://developer.android.com/media/optimize/audio-focus) | Em Android antigo, a aplicação precisa cooperar com foco e pausa; não pressupor imposição do sistema moderno |
| [SQLiteOpenHelper](https://developer.android.com/reference/android/database/sqlite/SQLiteOpenHelper) | Abrir/migrar/downgrade exigem o comportamento real do helper e schema; teste puro de DTO não basta |
| [SQLite backup](https://www.sqlite.org/backup.html) | Snapshot coerente; selecionar uma estratégia disponível no ambiente alvo |
| [SQLite, corrupção por cópia concorrente](https://www.sqlite.org/howtocorrupt.html) | Cópia de arquivo em uso e separação de journal/WAL podem comprometer consistência |
| [ELM327, datasheet oficial DSK](https://www.elmelectronics.com/wp-content/uploads/2017/01/ELM327DS.pdf) | Comandos, respostas e protocolo; separar ELM de transporte Bluetooth e ECU |
| [Claude Code subagents](https://code.claude.com/docs/en/sub-agents) | Configuração de modelo/esforço, campos aceitos, ferramentas e isolamento |
| [Claude Code model config](https://code.claude.com/docs/en/model-config) | Alias efetivo, suporte a esforço e precedência da configuração |

O datasheet ELM não certifica um adaptador clone nem a pilha GOC. A observação documentada de A5 indica identificação automática do protocolo 5; não é justificativa para forçar CAN/protocolo 6. A etapa conserva seleção automática e coleta três conexões elegíveis antes de discutir fixação.

## 4. Ferramentas e skills já usadas no projeto

Os repositórios abaixo são procedência para a instalação **já existente**, não uma ordem para atualizar tudo:

- [obra/superpowers](https://github.com/obra/superpowers): aplicar as skills de depuração, regressão, execução e verificação expostas na sessão;
- [rtk-ai/rtk](https://github.com/rtk-ai/rtk): limitar saída de comandos, preservando falhas e evidência original;
- [Graphify-Labs/graphify](https://github.com/Graphify-Labs/graphify): consulta de relações/impacto, confirmada por código; sem `label`;
- [JuliusBrussee/caveman](https://github.com/JuliusBrussee/caveman): comunicação concisa, se exposto; não apagar limitações técnicas;
- Context Mode: usar somente a instalação e os hooks existentes; não presumir ferramenta presente a partir de uma menção antiga.

H0 registra versão/commit instalado e nome real das skills. Sem ferramenta, usar a alternativa pequena prevista no contrato de agentes. Não baixar ROMs, firmwares, adaptadores de protocolo ou bibliotecas de áudio apenas para “ter mais referências”.

## 5. Materiais locais que o Claude precisa verificar

Os APKs privados não foram reinspecionados nesta revisão. O PC do projeto pode conter `firmware/extracted/S212101/carconfig/app/.app/CanAllInOne.apk`, cujo hash documentado é `351d63fcca19e0c51f08bb775d3c985c979d07de40f4cad7a183066bfc9bcfc3`. Conferir arquivo e hash antes de usar os resultados. A variante `system/app/CanAllInOne.apk` só entra se estiver disponível, sempre identificada separadamente.

O mesmo vale para logs `field*`, APKs 27/28 e chaves de assinatura: verificar localmente, sem enviá-los a serviços externos. O pacote inclui reproduções sintéticas e referências ao código, não material proprietário da central.
