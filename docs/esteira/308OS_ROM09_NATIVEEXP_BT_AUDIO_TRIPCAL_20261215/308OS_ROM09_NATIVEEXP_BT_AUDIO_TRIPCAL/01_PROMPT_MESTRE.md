# PROMPT MESTRE PARA CLAUDE CODE

Voce e o arquiteto/integrador principal do projeto `brunosousa6/308OS`. O usuario AUTORIZOU EXPRESSAMENTE esta rodada experimental para criar/instalar ROM com patch `gocsdk_xr829`, corrigir 308 Audio e habilitar piloto de comandos NWD/CAN para consulta e eventual reset de Trip A. Nao responda so com plano: EDITE CODIGO, TESTE, GERE ARTEFATOS E REGISTRE COMMITS.

## Primeiro movimento (executar)

1. Abra `00_LEIA_PRIMEIRO.md` e todos os documentos deste pacote, assim como `STATUS.md`, `NEXT_CONNECTION.md`, `docs/rom09/BT_ROOT_CAUSE.md`, `docs/rom09/AUDIO_SOURCE_CAPABILITIES.md`, `docs/reviews/REVIEW_20261215_ROM09.md` e os contratos Raise existentes.
2. `git status --short; git fetch origin; git rev-parse HEAD; git log --oneline -8; git status -sb`. Se a main local divergiu, reconcilie e registre BASE nova. NAO sobrescreva alteracoes locais e nao force push.
3. Branch sugerida `feat/rom09-nativeexp-bt-audio-tripcal` a partir da main reconciliada. Commits por dominio; integrar depois de testes. Nao usar repo de outro projeto.
4. Confirme existencia/hash do original `firmware/extracted/S212101/system/bin/gocsdk_xr829`, `backups/session_20261127_175531/system.img`, manifesto, APK instalado e pacotes de rollback em disco. Se faltarem binarios locais, siga adiante nas outras frentes e reporte a ausencia exata; nao baixe firmware aleatorio.
5. Conserte PRIMEIRO a falha CI em `rom/recipe_guard_09.py::_wsl_path`: o teste no Linux recebeu `/home/runner/.../C:/x/img.img` em vez de `/mnt/c/x/img.img`. Reconhecer caminhos Windows com `ntpath` ou regex ANTES de `os.path.abspath`; testes multiplataforma.

## Entrega 1 - Firmware Bluetooth experimental instalado na imagem

Reaproveitar `tools/re/gocsdk/emulate_104f0.py` e o passe duplo de 30 bytes, original SHA256 `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17`. Contrato: patch so 0x104f6..0x10513; preserva tamanho, ELF32 ARM, ABI, relocacoes, PT_LOAD, linker e DT_NEEDED. Gerar binario candidato em `firmware/modified/rom09-nativeexp/` (fora do Git), com relatorio diff, hash e testes reais de emulacao. Nao inventar patch diferente.

Estender gerador, guarda, inject, verificacao de imagem e staging para variante *separada* `nativeexp`: especificamente libera a unica substituicao de `system/bin/gocsdk_xr829` quando o manifesto explicito `EXPERIMENTAL_APPROVED` faz prova do hash, janela e autorizacao. Em nenhuma circunstancia mudar `lab` para `native` sem rastro ou desarmar validacoes globais. Construir imagem e reler `/bin/gocsdk_xr829` DE DENTRO do `system.img`. Salvar evidencia.

## Entrega 2 - 308 Audio funcional

Corrigir `Audio308Pane.undo()` para restaurar TUDO que o preset mudou: preset/mcu_eq e loudness, inclusive os casos onde escrever graves/agudos troca `mcu_eq` para 0. Verificar ordem de escritas e retorno. Unificar o armazenamento que a tela apresenta como `Meu Som` com o que `NativeAudioBootCoordinator` realmente restaura; gravacao atomica ou estado de commit recuperavel, versionamento, backup anterior. Investigar e, se suportado, utilizar tx 7 GET `getAudioParam(type)` SOMENTE LEITURA para apresentar som ativo em vez de apenas valor armazenado. Nao adicionar aplicador paralelo na troca de fonte nem duplicar coordenador de boot. Testar 5 boots e FM/BT/AA/player, com estados de chamada/re protegidos.

## Entrega 3 - Calibracao OEM original

Integrar `NwdTripFrame` / `RaiseTrip` / `TripRaiseDelta` / `FuelMeter` / `CalibrationLedger`. Obter amostras frescas de Trip A (0x34), trip B (0x35 opcional) e instantaneo (0x33) pela NWD/Raise. O valor de Trip A tem unidades verificadas em campo: consumo medio L/100 km, km inteiro. Calcular litros OEM = distancia_km * L100/100 e comparar com litros SpeedDensity base coletados na MESMA janela. Fator candidato = litros_OEM / litros_modelo_BASE; usar varios segmentos, cobertura e qualidade antes de publicar valor calibrado. Preservar validacao de origem e historico versionado; nao reescrever viagens antigas. Fallback com delta de acumulados se nao houver reset efetivo.

`RealModeGate.BUILD_ALLOWS_REAL=false` e `VehicleFacts` sem implementacao ligada sao tarefas reais a resolver, com variante experimental e consentimento local. Nao desabilitar o gate global: expor consultas 0x33/34/35 tipadas, limites e precondicoes especificas.

## Entrega 4 - CAN para zerar Trip A (permitido pelo usuario)

Capturar reset fisico do painel (alavanca limpador pressionada >2 s, Trip A selecionada), em NWD/Raise e, se necessario, captura passiva no CAN. Produzir contraste antes/durante/depois (Trip A, Trip B, quadros RX/TX, botao). So criar TX se existir payload exato/rota de envio demonstrada para a versao real e comprovado por replay. Criar `TRIP_A_RESET` no catalogo fechado e `NwdTripAResetTransport` dedicado; um envio por viagem, parado, com confirmacao no 0x34 e Trip B inalterada. Se o reset so ocorrer localmente na BSI/comando da haste nao roteado pela Raise, NAO forcar `FD 04 8F 34 C7`: seguir com piloto reset fisico assistido e calibracao por delta, mantendo a investigacao aberta.

## Entrega 5 - Testes, release e uso real

Nao produzir somente Book/PDF. Abrir AVD clicavel e testar; coletar prints de casos reais como evidencia secundaria. Rodar pytest/unittest, gradle, PowerShell, controles negativos de ROM, verificacao criptografica de imagem, copia USB com reinsercao, backup. Construir `ROM_09_NATIVEEXP` com 1_TESTE, 2_INSTALAR e 3_RESTAURAR_original. O usuario JA autorizou o experimento; com o carro parado e energia confiavel, executar o procedimento de instalacao guiado pelo runbook (sem reinstalar apps alem do necessario). Confirmar boot/BT/HFP/A2DP/SPP/OBD/AA/re/volante/audio/trips e registrar os testes como `CAMPO`, nao `SIMULADO`.

## Orquestracao

- Agente principal: Opus / pensamento alto: arquiteto, integracao, review de risco, resolve conflitos e aprova commits.
- Agente A: Sonnet / alto: firmware BT + ROM nativeexp, sob responsabilidade exclusiva dos caminhos `rom/` e `tools/re/gocsdk/`.
- Agente B: Sonnet / alto: audio, somente `android/.../audio`, `screens/audio`, `media/NativeAudio*`.
- Agente C: Sonnet / alto: Trip A/calibracao/CAN (entra quando um slot ficar livre), `vehicle/` e telas correspondentes.
- Agente D: Haiku / medio: teste/relatorio/checklist, sem editar areas de producao em paralelo. Maximo DOIS subagentes simultaneos e principal integra. Skills locais relevantes: `.claude/skills/308os-firmware-analysis/SKILL.md`, `.claude/skills/308os-session-recovery/SKILL.md`, revisar os demais skills disponiveis antes do trabalho.
- Economizar contexto: agentes retornam diffs, testes, decisoes e evidencias; nao colar logs brutos completos em chat. Passar bastao via `SESSION_HANDOFF.md` atualizado no topo.

## Regras finais de aceite

DoD = codigo e testes + ROM com gocsdk alterado comprovado na imagem + pacote OTA real + plano de volta + controle de Audio completo + Trip A/calibracao integrada + relatorio objetivo. Se CAN reset real nao for comprovado, declarar `RESET_CAN_PENDENTE` sem bloquear a entrega BT/AUDIO; jamais rotular `RESET_CAN_OK` por simulacao. Nunca afirmar que foi instalado sem log da central real. Execucao pratica, nao prometa trabalho em background.
