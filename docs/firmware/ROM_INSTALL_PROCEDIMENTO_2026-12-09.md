# Instalação da ROM 0.4-minimo pelo recovery NWD: procedimento (2026-12-09)

Decisão do proprietário: "monte o pacote pra gente instalar, vamos com tudo" (2026-12-09).
Pacotes: `rom/ota/` (update-binary + build_ota). Pendrive na central = `/usbhost` no recovery (`sda1`, vfat) e `/mnt/media_rw/udisk` no Android.

| Pacote (`/usbhost/308OS_STAGING/ota/`) | Modo | Imagem conferida | SHA-256 do zip |
|---|---|---|---|
| `1_TESTE_nao_grava.zip` | verify (não grava) | 0.4-minimo `4d3c356a…` | `997608b1…f800` |
| `2_INSTALAR_rom_0.4_minimo.zip` | write | 0.4-minimo `4d3c356a…` | `544b835c…a46e` |
| `3_RESTAURAR_original.zip` | write | original `ed8562d8…` | `dc0b6198…1aff` |

## Fatos que sustentam o método

Todos foram lidos da central em 2026-12-09, sem escrever nada.

- `last_log`: a central já instalou `/cache/update.zip` com `whole-file signature verified against RSA key 0`. A chave é a testkey (`res/keys` v1, e=3, SHA-1). Os três pacotes passam no verificador local, e o controle de 1 byte alterado reprova.
- Checagens próprias da NWD dentro do recovery:
  - data: `post-timestamp=1672200737` contra `ro.nwd.base-date.utc=1668600000`;
  - display id: o `system/build.prop` do pacote é `LTDZ_S212101`, igual ao da máquina.
- burnboot (boot0/U-Boot), LCD, boot, recovery, env e verity vinham do update-binary da NWD, **não do recovery**. O nosso só grava `by-name/system`.
- Não há dm-verity: `/system` monta direto de `mmcblk0p12`.
- O `/misc` (BCB) estava todo zerado e não havia `/cache/recovery/command`.

## Ensaios no Android da central (sem gravar na partição)

| Ensaio | Resultado |
|---|---|
| E-A: verify com o busybox do recovery | 1ª rodada: achou o bug de conta em 32 bits (`-2147483648`) e **não gravou nada**. Corrigido em `1f4bc96`. 2ª rodada: partição 4194304 setores ok, SHA-256 ok em 2m05s, **TESTE OK** |
| E-B: caminho de gravação (`dd` + releitura) num **arquivo** em `/data/local/tmp` | OK: gravado e relido idêntico (8m24s). Arquivo apagado |
| Pacote 1 no recovery real, 1ª rodada | Assinatura aceita, checagens NWD ok, script executado. Parou em `imagem nao encontrada`: o Git Bash tinha convertido `/usbhost` em `C:/Program Files/Git/usbhost`. Nada gravado. O gerador agora recusa caminhos fora de `/usbhost/` |
| Pacote 1 no recovery real, 2ª rodada | **TESTE OK**: assinatura verificada, partição ok, SHA-256 da imagem ok em ~2 min, `last_install` = 1, voltou ao Android sozinho |

## Passos na central

Ordem obrigatória. Pare no primeiro desvio.

1. Rodar o E-B. Ele precisa terminar com `OK: /system gravado e relido identico`, mas contra o arquivo. Depois apagar o arquivo de 2 GB.
2. Pré-voo:
   - `/misc` zerado e sem `/cache/recovery/command`;
   - pendrive montado;
   - hash dos 3 zips e das 2 imagens no pendrive;
   - central alimentada (motor ligado ou carregador).
3. **Pacote 1 (teste):**
   ```
   adb shell 'mkdir -p /cache/recovery; echo "--update_package=/usbhost/308OS_STAGING/ota/1_TESTE_nao_grava.zip" > /cache/recovery/command; echo "--locale=en_US" >> /cache/recovery/command; sync; cat /cache/recovery/command'
   adb shell reboot recovery
   ```
   Esperado: a tela do recovery mostra "Verifying…", depois "TESTE OK", e o Android volta sozinho.
   Depois do boot, ler `/cache/recovery/last_log` e `last_install`. Precisa conter `signature verified`, `TESTE OK` e status 1.
   **Abortar** se a assinatura for recusada, se aparecer "can't upgrade" ou se o recovery não voltar sozinho em 10 min. Nesse caso, olhar a tela e o `last_log`.
4. **Pacote 2 (instalar):** mesmo comando com `2_INSTALAR_rom_0.4_minimo.zip`. Sem `--wipe_data`.
   Esperado: "GRAVANDO", "relido identico" e o boot normal.
   Conferir depois:
   - `getprop ro.308os.rom` = `7.1-0.4-minimo`;
   - `ls /system/app/Os308Shell`;
   - o HOME do Android abre.
5. **Se não iniciar**, ou se o passo 4 terminar com ERRO: entrar no recovery e usar o pacote 3.
   - Com ADB disponível: mesmo comando com `3_RESTAURAR_original.zip`.
   - Sem ADB (boot em loop): é preciso entrar no recovery pelas teclas, o que **ainda não foi provado**. Esse é o risco que sobra.
| **Pacote 2 (instalar)** | **OK**: SHA-256 ok, gravado, `relido identico 4d3c356a…`, `last_install`=1, 437 s. Boot normal com `ro.308os.rom=7.1-0.4-minimo` e HOME = 308 OS |

Notas de campo:
- O `printf` do toolbox da central não aceita `--` e gravava só `--`: usar `echo`, e conferir com `cat` antes do reboot.
- `/data/local/tmp` é limpo a cada boot.
- O IP da central muda entre redes: confirmar antes de conectar.
