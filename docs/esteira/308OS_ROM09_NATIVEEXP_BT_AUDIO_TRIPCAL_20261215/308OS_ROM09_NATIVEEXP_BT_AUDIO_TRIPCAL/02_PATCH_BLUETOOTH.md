# Frente BT: transformar o patch existente em binario de ROM experimental

## O que existe (NAO refazer)

- NWD S212101. ELF original: `firmware/extracted/S212101/system/bin/gocsdk_xr829`.
- SHA256 original: `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17`.
- Funcao defeituosa: `sub_104f0` (`socket_on_spp_disconnected`). Busca primeiro slot ativo, nao compara indice SPP antes de fechar.
- Patch proposto: busca passe 1 por indice exato do SPP e passe 2 por slot pendente 0xff, somente na janela VA/offset de arquivo `0x104f6..0x10513` (30 bytes).
- Ferramenta: `tools/re/gocsdk/emulate_104f0.py`. Fixture: `tests/test_rom09_bt_emulation.py`, `tests/test_rom09_bt_spp_model.py`.
- Hash do ELF de LAB com aqueles exatos 30 bytes: `13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db`. Mesmo hash e NORMAL se o binario candidato reproduzir os mesmos bytes: nao adicionar byte cosmetico para escapar da restricao.
- Emulacao previa: C1 desconexao SPP celular preserva fd do OBD, C2 desconexao legitima do OBD fecha fd, C3 separa dois sockets, C4 escolhe vinculado antes de pendente, C5 fallback pendente, C6 tabela vazia, C7 SPP 0xff e falhas.

## Tarefas executaveis

BT-01. Capturar hashes, tamanho, modo e `security.selinux` do `gocsdk_xr829` de origem. Comparar `DT_NEEDED` e interpreter. Copiar artefato original para backup privado com SHA.
BT-02. Reexecutar `emulate_104f0.py` sobre o original; nao ler simplesmente um resultado antigo. Confirmar offset, bytes antes, mapa de relocacoes, callee-saved R4-R11, stack, ausencia de writes fora de tabela/pilha.
BT-03. Recriar o candidato `firmware/modified/rom09-nativeexp/gocsdk_xr829` usando o construtor existente, documentar a procedencia do mesmo patch. `firmware/modified/*` fica fora do Git.
BT-04. Gerar relatorio de bytes BEFORE/AFTER com offsets e SHA-256. Nao permitir diferenca fora dos 30 bytes; confirmar tamanho idempotente e verificacao reversa patch -> original.
BT-05. Acrescentar suite de stress no modelo/emulacao para ordens de evento: (a) OBD primeiro/celular depois; (b) celular primeiro/OBD depois; (c) SPP 0xff; (d) 3 slots ocupados; (e) queda simultanea/conexoes paralelas; (f) EOF do socket; (g) reconexao apos erro; (h) instancias com indices fora da faixa. `NO CLOSE` do fd OBD em queda do celular.
BT-06. Revisar `sub_69efc`/`G_MODE` e documentar limites de concorrencia. NAO alterar ATST19 nem outro byte nesta rodada (segunda variante so apos medir resultado do patch principal).
BT-07. Criar manifesto experimental com `EXPERIMENTAL_APPROVED=1`, `approved_by_owner=2026-12-15`, `evidence_class=ARM_EMULATED`, `hardware_field_proven=false`, `original_sha`, `new_sha`, `patch_window`, `test_results`, `rollback_image_sha`. Este contrato expressa AUTORIZACAO, nao `BT_PATCH_PROVEN` (prova inexistente). Validacao estrita contra o codigo e os bytes.
BT-08. Validar que a imagem ROM resultante contem o candidato, nao o arquivo original: usar `debugfs` (dump `/bin/gocsdk_xr829`), comparar SHA esperado e original, identificar diferencas fora do patch, conferir metadados.
BT-09. Empacotar e registrar na release a fonte do binario, sha, resultados, anexo de sucesso/erro do daemon apos boot.

## Criterio de aceite em laboratorio

- 10 testes existentes de emulacao executados COM BINARIO PRESENTE e todos verdes (um skip que ocultou firmware invalida a prova, mas nao todo CI no GitHub).
- C1-C7 positivos; novos negativos passam; controles negativos de base incorreta, arquivo diferente ou janela fora do patch recusam.
- Diferenca so nos offsets documentados. ELF original e candidato mesmo tamanho. `src_sha` e `dst_sha` cravados.
- Nenhuma alteracao em `gocsdk` BC03, `com.bt.bc03`, NWD can setting, dados ECU ou chip MCU.

## Criterio no carro (autorizado como experimento)

1. Boot com daemon GOC vivo, audio BT e HFP funcionando e OBD transmitindo PIDs 010C,010D,0105.
2. Reproduzir cenarios com celular conectando/desconectando enquanto OBD permanece em consulta. Verificar que fd do OBD nao cai quando SPP do celular cai.
3. Repetir 20 ciclos BT/OBD, duas rotas de ordem de conexao, uma chamada recebida, radio FM e Android Auto. Registrar logcat por evento.
4. Se daemon nao iniciar ou comportamento inesperado: marcar FALHOU e seguir roteiro de retorno a ROM 0.8; nao desabilitar guardas para tentar consertar no calor.

## Fontes internas

`docs/rom09/BT_ROOT_CAUSE.md` seccoes 3, 5, 9 e 10; `tools/re/gocsdk/emulate_104f0.py`; `tests/test_rom09_bt_emulation.py`; `tests/test_rom09_bt_spp_model.py`; `docs/rom09/AUDIT_BASELINE.md`.
