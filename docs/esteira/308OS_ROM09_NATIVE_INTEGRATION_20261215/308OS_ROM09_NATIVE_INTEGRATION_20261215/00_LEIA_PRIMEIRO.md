# 308OS ROM 0.9 — Native Integration

**Data da auditoria:** 15/12/2026. **Repositorio:** `brunosousa6/308OS`. **HEAD conferido:** `653004474736ae97c668f351eab4c8500905a89c` (muda com novos commits: buscar `main` ao iniciar). **Base fisica:** ROM 0.8, Android 7.1, Allwinner T3/K2001N; APK vc50 instalado. **Estado:** PLANO, nenhum patch de firmware realizado ou autorizado por este documento.

## Missao

Transformar o 308OS na interface principal do automovel, com duas novas experiencias: **308 Audio** (equalizacao, perfis, loudness, bass boost, memoria) e **Conexoes** (telefone Bluetooth, musica BT, OBD2 e Android Auto). Investigar e corrigir a falha de SPP da NWD que derruba o OBD quando o telefone abre um segundo SPP. Evoluir a ROM a partir da NWD original, preservando todas as funcoes essenciais do veiculo.

## Prioridades imutaveis

1. Nao perder camera de re, chamada HFP, radio FM, Android Auto, CAN/MCU, comandos de volante, OBD, partidas e historico de viagens.
2. Corrigir de fato o problema `gocsdk_xr829` / `nwdbt` — nada de chamar reboot automatico de solucao definitiva.
3. O 308OS deve substituir a **tela** do equalizador NWD, nao apagar prematuramente o servico ou o APK `com.nwd.audioset`.
4. Dar controle verificavel de bass/treble/fader/balance/loudness e Bass Boost conforme capacidade de cada rota. Nao prometer 32 bandas nativas se nao existem no hardware.
5. OBD e telefone simultaneos sao criterio de aceite, com 20 ciclos de reconexao, sem estourar a tabela de SPP.
6. O firmware so vira instalavel depois de recovery e rollback comprovados na unidade-alvo. Nao fazer flash automaticamente.
7. A ROM 0.9 e **Android 7.1 compativel**, nao uma migracao para Android 10/11/13; Fluoride direto e kernel mainline ficam em laboratorio ate prova fisica.

## Resultado contratual

Entregar: fonte da branch, investigacoes de engenharia reversa com evidencias, UI 308 Audio + Conexoes, CI verde, simuladores de falha, patch NWD **somente se validado**, receita ROM 0.9, diff allowlisted, manifesto e SHA, pacote candidato e roteiro de retorno. Se o patch de SPP nao for seguro, relatar ROM09_BT_NOT_PROVEN, manter o binario intacto e nao aprovar release que declare o Bluetooth resolvido.

## Ordem de leitura

`01_AUDITORIA_GITHUB.md` -> `02_ARQUITETURA_E_NWD.md` -> `03_BLUETOOTH_CORRECAO.md` -> `04_308_AUDIO.md` -> `05_TELA_CONEXOES.md` -> `06_ROM09_BUILDER.md` -> `07_TESTES_GATES.md` -> `08_EXECUCAO_CLAUDE.md`. As tarefas estao em `MODELOS/TAREFAS.csv` e o prompt operacional em `09_PROMPT_MESTRE_CLAUDE.md`.

## Distincao entre provas

- CONFIRMADO_EM_FONTE: verificacao em fonte/codigo da NWD ou no Git.
- CONFIRMADO_EM_CAMPO: log e sessao reais no Peugeot.
- PROVAVEL: inferencia de multiplas evidencias, ainda sem reproducao do mecanismo interno.
- SIMULADO: testes em fakechip/AVD, nunca equivalentes a prova fisica.
- BLOQUEADO: falta de prova que impede envio ao carro.

Mantenha esses rotulos em todos os relatarios de conclusao.
