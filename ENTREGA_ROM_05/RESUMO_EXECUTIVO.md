# ROM 0.5 — resumo executivo (2026-12-10)

**Estado: `GERADA_NAO_AUTORIZADA_PARA_FLASH`.** Existe uma candidata única, verificada offline. Não foi gravada na central e não deve ser gravada até G13 (pendrive relido após reconectar) e G14 (recuperação com Android que não inicia comprovada) passarem e o proprietário autorizar expressamente.

## O que mudou para o motorista (app 0.9.0 vc35 embutido na ROM)

| Antes (foto de 10/12) | Agora |
|---|---|
| "Estimado · vencido há 499126 h" | idade real pelo relógio monotônico; viagem restaurada = "restaurado, sem dado novo"; idade absurda = "idade desconhecida" |
| viagem podia fechar ou distorcer com salto de hora (GPS/NTP) | hora civil só carimba; duração e fim pelo monotônico (24 testes) |
| "100% respostas válidas" sem base | "N válidas / M tentativas"; zero tentativas = "sem amostra" |
| PID ausente sem explicação | por PID: anunciado ou não pela ECU (bitmask real), sem resposta, não consultado, sem decoder |
| notas pálidas (contraste 2,1–3,9:1) | ≥ 4,6:1 dia e noite; textos de 12 sp no OBD; sem redesenho de texto igual a 1 Hz |
| Info Car sem explicação | espelho somente leitura do perfil CAN (Raise FD, 38400 bit/s); Trip A/B segue "sem quadro Raise" até haver quadro real |

## Fatos sobre o carro (classificados)

- ECU anuncia (bitmask real de 01, 04 e 06/12): 01 03–07 0B–0F 11 13–15 1C 21 47 56. **Não anuncia** MAF (10), nível (2F), tensão (42), etanol (52), óleo (5C) — **confirmado**; não é defeito do Bluetooth.
- Consumo é **estimativa** Speed Density (MAP/RPM/IAT, VE 0,80 não calibrada, E30 padrão). 5,9 km/L da foto **não é medição**; incerteza de dezenas de %. Calibração: dois abastecimentos de tanque cheio.
- Perfil do veículo: 308 2015 EC5 Flex 1587 cm³ (documento oficial) — **confirmado**; o "2013" das conversas antigas está superado.

## Imagem e pacotes

- `system_308os-7.1-0.5-integrado.img` SHA-256 `95571a49130c951862dbb45493fe05ebb9b1fb8891c49fd2a8ea818de39bae1c`, a partir do original `ed8562d8…`; 3 arquivos adicionados, 1 alterado (build.prop: 2 chaves), allowlist OK, conteúdo NWD OK, e2fsck limpo, `APROVAVEL=SIM`.
- Controle negativo: 1 byte mudado numa cópia descartável foi reprovado.
- Pacotes assinados: `1_TESTE_nao_grava_0.5.zip` (só confere), `2_INSTALAR_rom_0.5.zip`, `3_RESTAURAR_original.zip`. Hashes: `SHA256SUMS_ROM_05.txt`; manifesto: `manifest_release.json`.
- Pasta pronta no PC (fora do Git): `firmware/builds/usb_ROM_05/308OS_STAGING/ROM_05`.

## Testes

JVM 1619 + 1619 (eval/launcher, `--rerun-tasks`) verdes · Python 815 verdes · PowerShell 254 verdes · AVD API 25 1024×600 (screenshots fora do Git) · CI GitHub verde no último commit de código `10d1e88` (run 48563983289). Nada disso prova ECU, CAN/MCU, áudio, ré ou recovery físico: ver `BOLETIM_COMPATIBILIDADE.md`.

## Defeitos achados e corrigidos nesta sessão

1. CI vermelho (`CanProfile.java` exigido e inexistente; depois caminho congelado) — corrigido.
2. Relógio civil × monotônico no painel (499126 h) e no gravador de viagens — corrigido.
3. `stage_05` lia o hash do **original** no `.sha256` de 3 linhas e recusava a candidata — corrigido com teste.

Próximo passo exato: `NEXT_TASK.md`.
