# AVISO: NAO UTILIZAR GERADOR DE PATCH DE REFERENCIA NO REPOSITORIO VIVO

O GitHub HEAD dc2b3e36 JA CONTEM o fluxo de patch aprovado `rom/nativeexp_approval.py`, `tools/re/gocsdk/build_nativeexp_candidate.py`, `rom/inject.sh`, ROM09 nativeexp e testes. **Os scripts e codigos aqui sao biblioteca historica/didatica**, nao substituem os do repositorio nem devem escrever firmware original. Para 1.0, Claude usa APENAS os scripts versionados no Git como fonte da verdade e compara hashes/seguranca.

# Codigo de referencia executavel

A pasta `java/` contem quatro politicas Java 8 sem Android, com testes `SelfTest`: WheelRoutePolicy308, BlackBoxRing308, SmartVolumePolicy308, OemFuelWindow308. Executar `python3 scripts/verify_reference.py`: compila e roda asserts; nao escreve em ROM/aparelho. Estes codigos **NAO** substituem as classes production no repo: um agente precisa transplanta-los ao package `br.os308.shell` e conectar os caminhos Android/AA/NWD.

`apply_gocsdk_dualpass.py` aplica patch ONLY ao arquivo original OFFLINE, compara SHA do binario original e janela de bytes, SHA novo e gera sidecar. Exemplo so de verificacao, sem criar arquivo: `python3 scripts/apply_gocsdk_dualpass.py --src C:/308OS/firmware/extracted/S212101/system/bin/gocsdk_xr829 --out C:/308OS/firmware/modified/rom100/gocsdk_xr829`; com `--write` cria copia nova sob path informado, nunca grava central.

`check_staged_goc.py` recebe um arquivo ext4 system.img ja construido: `python3 scripts/check_staged_goc.py --img /path/system_308os-7.1-1.0.0-native.img`. So leitura via `debugfs`, confere imagem 2GiB, extrai o gocsdk para temp, compara hash patch e verifica label. Não verifica assinatura de OTA nem sucesso no hardware.

`verify_reference.py` imprime 4 casos self-test (54 assertions Java) e 5 checks sinteticos do patch; nao afirma que o gocsdk proprietario real foi testado aqui. Artefatos originais e chaves privadas nao estao neste ZIP por design.
