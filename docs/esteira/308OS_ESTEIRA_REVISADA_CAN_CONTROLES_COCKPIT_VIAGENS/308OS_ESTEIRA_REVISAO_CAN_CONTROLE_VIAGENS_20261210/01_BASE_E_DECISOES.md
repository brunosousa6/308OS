> **REVISAO DE ESCOPO:** leia `00_LEIA_PRIMEIRO_REVISAO.md` e `12_PROMPT_MESTRE_REVISAO.md` antes deste documento. Restricoes genericas antigas de pesquisa/implementacao de controle estao substituidas; permanecem os gates de transmissao real.

# Base técnica verificada e mudança de postura

## Estado e referência de verdade

- GitHub `main` em 2026-12-10: `1d3c3bb7ddd8f164cfca25588b7a53cd1972bdfe` (verificar novamente antes de executar).
- ROM 0.4 vc33: instalada via NWD recovery em 09/12, boot normal; pacotes de restauração existem, **mas não foram exercitados com Android que não inicia**.
- ROM 0.5 vc35: candidata criada offline, imagem SHA-256 `95571a49130c951862dbb45493fe05ebb9b1fb8891c49fd2a8ea818de39bae1c`, aprovada em verificação filesystem/conteúdo/CI/AVD. Pasta local documentada `firmware/builds/usb_ROM_05/308OS_STAGING/ROM_05`; o Git não contém o binário. `gates.json`: G13 pendente (USB após reconexão), G14 bloqueado. **Não sobrescrever.**
- OBD: a ECU real usa `ATDPN=A5`, ISO 14230-4 KWP rápido. Novo ELM estável na foto; não reabrir projeto de substituir GOC ou recomendar hardware. Respostas reais 0100=`BE3EB811`, 0120=`80000001`, 0140=`02000400`, detalhes em `docs/research/ECU_PIDS_REAIS_20261210.md`.
- Pelo modo 01, `012F` nível, `0152` etanol, `0110` MAF e `015E` fuel rate não anunciados. Isso **não** atesta ausência no BSI ou parâmetros diagnósticos proprietários.
- Raise é uma **caixa CAN com protocolo serial próprio FD** na UART `/dev/ttyS4` controlada por `com.nwd.can.setting`, **não uma interface SocketCAN genérica**. O 308 OS recebe `CarInfo` por callbacks e dados Trip por log debug condicionado.
- Perfil do projeto: **308 Active modelo 2015, EC5 Flex, 1587 cm³** segundo documento oficial citado pelo relatório `CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md`; não reverter automaticamente ao ano 2013 de conversas mais antigas.

## O que o usuário decidiu em 10/12

**Permitir maior iniciativa em consultas ativas informativas**, começando pelo trio 0x8F 33/34/35 já usado pela própria NWD. Registrar aprovação específica da exceção de ADR-018 para IMPLEMENTAR e preparar/realizar ensaio SUPERVISIONADO. A palavra **consulta** não torna toda escrita segura: diferenciar byte enviado ao conversor Raise de comando real para BSI/ECU/módulo automotivo.

Escopo permitido agora:
1. Pesquisar, codificar e testar offline `TripQuery` com allowlist dos 3 pedidos observados.
2. Preparar tela de diagnóstico com botão manual e kill switch.
3. Quando o proprietário estiver presente e confirmar no campo, ensaiar **somente** essas três consultas, inicialmente uma por vez, carro parado.
4. Capturar RX/TX e comparar ao Info Car original.

Fora da autorização:
- Arbitrário `byte[]` para Binder ou UART; modificar perfil CAN/firmware da Raise/BSI/ECU; CAN raw, atuadores, iluminação, travas, telecodificação, limpador DTC, modo programação/bootloader ou desbloquear sistemas de segurança.
- Pedidos proprietários de BSI/ECU vindos da internet **sem identificação da ECU/prova de correspondência com este carro**, mesmo chamados read-only.

## Por que a consulta à Raise faz sentido

O APK `com.nwd.can.setting` envia espontaneamente o trio ao abrir seu TripFragment; as capturas de 06/12 mostram `FD048F33C6`, `FD048F34C7`, `FD048F35C8` e respostas em dezenas de milissegundos. A liberação restrita é **muito menos invasiva** do que substituir o driver serial e permite corrigir a defasagem de Trip A/B. A única interface remota que chega a escrita na UART é Binder tx5, mas exige encapsulamento rigoroso no app; `NwdTxGuard.isAllowed(5)` deve permanecer `false` para caminhos genéricos.

## Prioridades de produto

1. **Trip A/B e autonomia** via Raise (padrão nativo já observado).
2. **Tank level** pela BSI ou Canal CAN que realmente exponha a informação; `mOilSurplus` existe no DTO mas não é preenchido pelo analisador Peugeot atualmente.
3. **Mistura Flex** via parâmetro proprietário da ECU se for demonstrada leitura, caso contrário modelo estimado baseado em abastecimentos.
4. **Cockpit V2 visualmente distinto**, conforme especificação de 08/12, com dados honestos e modo Clássico.
5. **ROM 0.6** em substituição futura da atual — não entregar somente APKs.

## Documentos fonte do projeto

- `docs/decisions/ADR-004-veiculo-somente-leitura.md`, `ADR-006...`, `ADR-018-consulta-ativa-tripinfo-proposta.md`
- `docs/research/NWD_TRIPINFO_RE.md`, `NWD_CANSETTING_RE_2.md`, `RAISE_TRIP_AB_C07_20261210.md`, `ECU_PIDS_REAIS_20261210.md`, `CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md`
- `docs/308OS_PROMPT_COCKPIT_V2_CLAUDE.md` ou cópia fiel em `FONTES_ORIGINAIS/`.
- `ENTREGA_ROM_05/{RESUMO_EXECUTIVO,manifest_release.json,gates.json,NEXT_TASK.md}`.
