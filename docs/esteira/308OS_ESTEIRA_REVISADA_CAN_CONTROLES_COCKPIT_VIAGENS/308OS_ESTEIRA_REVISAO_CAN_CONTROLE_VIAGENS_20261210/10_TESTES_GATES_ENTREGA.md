# Gates e aceite da esteira unificada

**Três produtos diferentes:** (A) consulta CAN informativa ativa, (B) Cockpit V2 e (C) ROM 0.6. Testes em um não comprovam o outro. Os estados abaixo são modelos de gate; preencher com **evidência real** depois da execução. Script opcional `scripts/check_gates.py` lê `modelos/gates_06_TEMPLATE.json` ou gate real fornecido e recusa declarar FLASH_READY sem GATE_RECOVERY físico.

| ID | Gate | Teste/evidência específica | Quando considera PASS |
|---|---|---|---|
| G00 | Continuidade | HEAD, `git status`, backups, candidatos 0.4/0.5 intocados | fontes identificadas e protegidas |
| G01 | ADR Consulta ativa | ADR-018 emenda aprovada para as 3 consultas, separada de escrita geral | escopo e reversão documentados |
| G02 | TX estático | 3 quadros exatos e array 5 bytes com reserva, todos demais recusados | testes negativos e positivos JVM |
| G03 | Binder seguro | fake `transact(5)`, morte serviço, timeout, sem generic raw API | testes/AVD, sem UART paralela |
| G04 | RX / credibilidade | checksum, temporal, 0x34 ambíguo, sentinelas, stale, sem log não declara sucesso | replay 21 frames + falhas |
| G05 | Campo CAN ativo | 1 quadro e depois 1 trio, carro parado, rádio/ré/telefone preservados | prova física assinada pelo responsável |
| G06 | Nível BSI | matriz de fontes, comportamento comprovado vs tanque/painel | ou `NAO_DISPONIVEL` explícito, sem fabricação |
| G07 | Mistura ECU | identificação ECU e parâmetro de leitura, ou fallback estimado rotulado | nenhum percentual inventado |
| G08 | Consumo | fórmula SpeedDensity com VE/E30, cobertura ≠ precisão, comparação OEM | testes origem/frescor/estimativa |
| V01 | Cockpit V2 real | screenshot AVD antes/depois, veículo 55/45 e coluna 3 | redesign visual inequívoco |
| V02 | UX, acessibilidade | contraste, 1024×600, 48dp, sem cortes, estado real | testes e capturas |
| V03 | Persistência/Clássico | tema V2→Classic sem reset e 29 viagens preservadas | testes preferências/banco |
| G09 | Build APK novo | vc36+, signer compatível, ARMv7, minSdk25, HOME | `apksigner` e AVD |
| G10 | ROM 0.6 integrada | base NWD original, allowlist/hashes/ext4/controle negativo, assets | `APROVAVEL_OFFLINE` |
| G11 | OTA/USB | três ZIP assinados, imagem e originais corretos, mídia relida | hashes conferidos após reconexão |
| G12 | Recuperação comprovada | Android não inicia → recuperar por método testado | **PASSOU_CAMPO obrigatório para flash** |
| G13 | Autorização expressa de instalar | proprietário presente decide instalar nova ROM após provas | **AUTORIZADO_CAMPO**, nunca inferido |

**Uma solicitação 0x8F informativa NÃO exige que G12 esteja aprovado**: ela é um ensaio separado e pode ser realizada no firmware 0.4 existente usando uma implementação de diagnóstico compatível somente quando instalada/autorizada no dispositivo pelo usuário. Porém esta esteira **não obriga instalar APKs**; se o usuário prefere atualizações via ROM, mantenha o ensaio como parte do plano do próximo firmware, sem fazer alterações improvisadas por ADB. A atividade de campo para TX e a instalação da ROM são decisões diferentes.

## Regressões automáticas obrigatórias

- JVM `testEvalDebugUnitTest` / `testLauncherDebugUnitTest` (alvos alterados primeiro, suite completa no fechamento).
- Python `pytest`/`unittest` conforme repo; PowerShell tests e CI GitHub, sem alegar sucesso se workflow ainda em progresso.
- AVD API25, 1024x600, fotos reais de screenshot do aplicativo, differ visual, ajustes V2/Clássico, APIs media/AA, execução com leitura ausente.
- Ferramentas `rom/check_images.sh`, `rom/fsck_gate.sh`, `rom/check_essentials.py`, recipe validator, `stage_06`, hash de cada arquivo conservado e 1 byte mutado (reprova).
- Static guard: não existe envio em boot; não existe `transact(5)` não encapsulado; a Vehicle API é apenas dados; UART permanece com a NWD; modo simulado não transmite nada; não mudou boot/recovery/carconfig/MCU/vendor apps.

## Relatório final obrigatório

Gerar `ENTREGA_ROM_06/RESUMO_EXECUTIVO.md`, `ENTREGA_ROM_06/PROGRESSO.md`, `ENTREGA_ROM_06/NEXT_TASK.md`, `ENTREGA_ROM_06/gates.json`, `ENTREGA_ROM_06/manifest_release.json` (ou caminhos novos equivalentes), `docs/ui/cockpit-v2/RESULTADOS.md`, `docs/research/RAISE_ACTIVE_RESULT.md`, `docs/research/BSI_TANQUE_MATRIZ_REAL.md`, `docs/research/EC5_ETANOL_READOUT.md`. Incluir SHA do código, do APK, da imagem e dos três ZIPs, testes, fotos, funções de risco desligadas e instruções de rollback; nenhum arquivo inventado se não puder ser gerado.

**Se G12 não passar, status da ROM é `GERADA_NAO_AUTORIZADA_PARA_FLASH`.** O Claude deve continuar as tarefas offline, não bloquear o desenvolvimento e não fingir instalação. Se dados BSI/etanol não forem obtidos, não bloquear Cockpit V2 ou consulta 0x8F, mas avisar ao usuário que os valores continuam indisponíveis.
