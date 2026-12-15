> **REV02 — leitura subordinada ao Git HEAD dc2b3e36:** Codigo 0.9 nativeexp (patch, inject, staging), 308 Audio (Undo/TX7), TripCalibrationMath/Sampler e tela Conexoes ja existem. NAO seguir instrucoes de reimplementacao dessas partes. Resolver so os deltas listados em `06_BACKLOG_EXECUTAVEL.csv`; o Claude pode usar Codex conforme `07_CLAUDE_CODEX_EXECUCAO.md`.

# Contrato de produto e release ROM 1.0.0

## O que a palavra FINAL significa
ROM 1.0.0 deve ser a imagem unica de uso diario do Peugeot. Nao significa ausencia de bugs, nem prometer tecnologias cujo protocolo OEM ainda nao foi comprovado. A imagem e final quando inicializa, preserva todos os controles essenciais, aplica o patch GOC real, opera audio e volante, e passou por um conjunto de testes fisicos registrados. Experimentos opcionais podem permanecer desabilitados, com rotulos honestos.

## Condicoes inegociaveis
1. So imagem derivada do ORIGINAL NWD hash `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49`; nunca construir sobre imagem 0.8 ou 0.9 ja alterada.
2. Modificar somente arquivos autorizados e com diff logico. Preservar bootloader, boot.img, recovery.img, DTB, kernel, MCU, CAN Raise, receptor de re, radio service, rotas HFP.
3. `system/bin/gocsdk_xr829` deve ser diferente do original somente na janela 0x104f6..0x10513 (30 bytes), se hash base confere. Checar hash real interno da imagem.
4. 308OS como HOME e ajustes proprios, OEM backend necessario fica intacto e com fallback; sem dois players/sessoes roteando teclas simultaneamente.
5. Sem travamento do processo principal em chamadas Binder; telas sem CTD ou corte em 1024x600; drive mode considera velocidade vencida como desconhecida.
6. Controle do volante deve mostrar *um evento fisico => uma acao*. OBT acoes de NWD e AA nao devem competir.
7. Audio: sliders so demonstram ativo se hardware/sessao refletiu; perfis atomicos; DESFAZER realmente restaura preset e loudness.
8. Consumo: sempre distinguir medido OEM, inferido Speed Density e ausente. Nada retroajusta valores historicos.
9. Blackbox: limite de armazenamento e opt-in, sem contatos/telefones, MAC/identificadores mascarados no export; dados sensiveis nao entram no Git.
10. Teste e retorno ao firmware anterior existem em USB separado, no carro parado. Prova R2 independente do Android e beneficio, mas a autorizacao do experimento permite RC de campo sem R2 fisicamente comprovado se backup intacto e usuario presente; registrar a exposicao, jamais encobrir.

## Estados por funcionalidade
`CONFIRMADO_CODIGO`, `PASSOU_TESTE`, `SIMULADO`, `CAMPO_VALIDADO`, `EXPERIMENTAL_ATIVO`, `EXPERIMENTAL_DESLIGADO`, `NAO_SUPORTADO`, `BLOQUEADO`. Cada estado deve ter evidencia identificavel e data. Teste JVM nao equivale a som ouvido e captura de CAN nao significa comando aceito pelo painel.

## Politica de degradacao
- Se gocsdk modificado nao iniciar: restauracao da imagem original, sem tentativa repetitiva de boot loops.
- Se OBD falhar mas BT telefone continuar: impedir reconexao agressiva; marcar SPP travado e salvar blackbox; user ve causa.
- Se comando volante for incerto: entregar a NWD, nunca duplicar por adivinhacao.
- Se TX CAN ativo falhar: reverter piloto e usar diferenca de acumulados.
- Se Smart Audio nao reconhecer fonte/velocidade: sem ajuste automatico (sinal faltante nao significa 0 km/h).
- Se tensao indisponivel: mostrar nao disponivel, nao estimar bateria.
- Se Waze nao expor radar: manter aviso sonoro via AA, nao apresentar radar falso.
