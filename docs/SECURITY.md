# SECURITY — segurança e preservação do hardware

## Regras obrigatórias da fase (instrução §15)
Não conectar à central nesta fase · não modificar partições reais · sem flash/erase/format · não atualizar o MCU ·
não desbloquear o bootloader · não desabilitar mecanismos de segurança · não instalar firmware desconhecido ·
não tratar simulação como real · não tratar root como garantia de recuperação · não presumir compatibilidade entre placas ·
nada que interfira em sistemas críticos do veículo · computador de bordo **somente leitura** · preservar ré, volante, rádio,
áudio, BT, GPS, CAN e energia.

## Controles implementados
| Controle | Onde |
|---|---|
| Guarda de comandos destrutivos (regex: `of=`, mkfs, flash, erase, rm, setprop, mount, pm/am com efeitos, redirecionamento, sysfs…) | `scripts/lib/Adb308.psm1`, `toolkit/device.py` — 19 + 10 testes |
| Backup de partição só com `-Authorize` + MapHash do mapa revisado; mapa simulado não autoriza backup real | `07_backup_partitions.ps1` |
| Coleta de arquivos limitada a `/system`, `/vendor` e configs; `/data`, `/sdcard` e `/dev/block` negados | `toolkit/backup.py` |
| Redação de serial, MAC, IMEI, Android ID, SSID, VIN | ambos |
| Sem função de flash | toolkit/scripts |
| Vehicle API sem métodos de escrita; provider NWD bloqueado até haver evidência | `vehicle/*` |
| ROM Builder: pacotes NWD protegidos, operações de imagem/bootloader/MCU bloqueadas, identidade do device imutável | `toolkit/rombuilder.py` |
| `.gitignore` exclui backups, firmwares, imagens, APKs, chaves e relatórios locais | raiz |
| Toolkit web escuta só em 127.0.0.1; zip-slip bloqueado na extração | `server.py`, `firmware.py` |

## Riscos observados na central (diagnóstico)
- ADB root sem autenticação adicional, exposto na rede Wi-Fi (TCP 5555): **qualquer dispositivo na mesma rede pode controlar a central.** Recomendação: usar só em redes próprias e desligar o ADB por Wi-Fi fora das sessões de desenvolvimento.
- Build `test-keys`: qualquer pacote assinado com as chaves públicas de teste do AOSP pode se passar por app de sistema.
- Patch de segurança de 2017: muitas vulnerabilidades públicas. Evitar navegação web e APKs de fontes desconhecidas.
- O app 308 OS pede só: Wi-Fi/BT (alternar), áudio, WRITE_SETTINGS (brilho, opcional) e o listener de notificações (opcional).
