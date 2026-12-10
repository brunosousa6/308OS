# Roteiro curto da próxima visita (supervisionado, NÃO executar automaticamente)

Base completa: `docs/esteira/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/.../09_CAMPO_PROXIMA_VISITA.md`. Carro parado para mexer em menus; ninguém opera o app dirigindo. A 0.4 instalada continua sendo o estado de referência.

## A. Observação com a ROM 0.4 (antes de qualquer gravação) — ~30 min

1. OBD: conectar o ELM novo 3 vezes; anotar `ATDPN`, linha "N válidas / M tentativas" (só existe na 0.5: na 0.4 anotar a taxa) e quais PIDs mostram valor. Esperado pela bitmask: sem MAF, nível, tensão, etanol e óleo.
2. Viagem: desligar e religar a ACC parado; ver se "Gravando desde" fecha/reabre e se o texto de ignição muda. Fotografar a tela.
3. Info Car OEM aberto + aba Trip A/B do 308 OS: anotar se aparece algum quadro Raise. Nada de `0x8F`, nada de mudar CAN.
4. Tela "ROM e serviços": anotar o valor da chave `canapp_debug` (só existe na 0.5; na 0.4, pular).
5. Áudio: AA → FM → BT → FM → AA com volume baixo; uma chamada parado; engatar ré. Só observar.

## B. Pendrive (G13) — no PC, antes de sair

1. `python rom/ota/stage_05.py copy --dir firmware/builds/usb_ROM_05/308OS_STAGING/ROM_05 --dest F:\308OS_STAGING\ROM_05`
2. Ejetar, reconectar, `python rom/ota/stage_05.py verify --dir F:\308OS_STAGING\ROM_05` → deve dar "OK: 6 arquivos conferem".
3. Backup original + ROM 0.4 em **outra** mídia física, com hashes conferidos.

## C. Gravação da 0.5 — BLOQUEADA

Só com: G13 aprovado, G14 aprovado (restauração ensaiada sem Android funcional), e autorização expressa do proprietário no dia. Sem isso, sair com a 0.4 intacta. `1_TESTE_nao_grava_0.5.zip` pode ser usado para conferir a imagem no pendrive pela recovery NWD (não grava).

## Relatório

`docs/field/ENSAIO_ROM05_<data>.md`: hora, adaptador/protocolo, PIDs por estado, ACC/viagem, Raise, áudio, hashes. Não chamar "testado" o que não foi visto.
