# ROM 0.5 — build real, entrega USB e recuperação

**Objetivo:** `system.img` 0.5 real, não uma simples atualização por APK. A imagem deve incluir o novo launcher (vc>=35), recursos 0.5 (somente os testados) e os dados necessários da integração, a partir da `/system` ORIGINAL NWD; boot/recovery/MCU/carconfig/nwdprivate não são tocados.

## Pré-condições

- Worktree reconciliada e teste CI verde (Python, PowerShell, Android).
- APK integrado testado por JVM/AVD API25, compatível com ARMv7 e assinado com mesmo certificado do vc33 da central. Incremento real de `android/version.properties` com `VERSION_CODE>=35`. A execução não pode ser confundida com instalação de APK.
- Originais com hashes conferidos: `backups/session_20261127_175531/system.img` SHA-256 `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49`; ROM 0.4 congelada SHA-256 `4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc`. Não usar o 0.4 como base incremental.
- Cópia de backup em outra mídia física verificada por SHA-256; `recovery`, `boot`, `carconfig`, `head_64MiB` preservados. Não publicar as imagens nem chave privada em GitHub.
- `rom/make_recipe_05.py` atualmente aceita `MIN_VC=34`, enquanto `tests/test_rom05_ota.py` exige 35. Alinhar ambos com vc>=35.

## Procedimento offline (respeitar sintaxe real do HEAD)

1. Medir APK local por `rom/apk_measure.py`, comparar assinante, `minSdk<=25`, HOME activity, versionCode e hash. Construir launcher ARMv7; eval pode existir para AVD, mas não é opção de instalação principal.
2. Validar conteúdo `rom/overlay/308os_rom_features.json`: `obd_pipeline=observe`, `raise_mode=observe`, `can_profile=read_only`, `nwd_state=observe`; `bt_pairing`, `can_config_write`, `audio_pt2313_i2c`, `nwd_volume_set`, `steering_remap`, `raise_tx` continuam `off` até provas específicas. A feature real no código deve corresponder ao rótulo, não só ao JSON.
3. Gerar receita com `python rom/make_recipe_05.py --apk <caminho real do APK launcher vc>=35> --out rom/308os-7.1-0.5-integrado.json`. Verificar sha do original, `add_app`, `add_file` e exatamente dois `set_prop`; não adicionar removals ou privilégios silenciosos.
4. Em WSL e a partir da raiz, executar `bash rom/build_05.sh rom/308os-7.1-0.5-integrado.json`, capturar logs e verificar `SUMMARY.txt`: `allowlist=OK`, `content=OK`, `APROVAVEL=SIM`; checar `e2fsck`, metadados, conteúdo preservado por SHA e tamanho 2 GiB.
5. Rodar `rom/negative_control_05.sh` conforme help/uso REAL do arquivo. Corrupção deliberada em cópia descartável deve ser detectada; nunca tocar nos originais.
6. `python rom/ota/stage_05.py build --build-dir firmware/builds/308os-7.1-0.5-integrado --out firmware/builds/usb_ROM_05` e `verify --dir ...` usando caminhos retornados. Conferir assinatura com recovery keys extraídas e hashes do **ZIP e da imagem externa ao ZIP**. Pacotes esperados: `1_TESTE_nao_grava_0.5.zip`, `2_INSTALAR_rom_0.5.zip`, `3_RESTAURAR_original.zip`. Não executar `2_` ou `3_` no carro automaticamente.
7. `stage_05.py copy` para pendrive selecionado, sem formatar/sobrescrever artefato com hash distinto. Ejetar/reinserir e recalcular tudo do pendrive, registrar resultado e serial físico da mídia apenas em relatório privado se útil.
8. Gerar manifesto com SHA-256 completo da original/0.4/0.5, APK, receita, flags, pacotes e relatório de testes. `rom/make_recipe_05.py` permite staging, não é comprovação de firmware validado no hardware.

## Condição de segurança para campo

**A ROM 0.4 já foi instalada com sucesso** por pacote recovery, mas o pacote `3_RESTAURAR_original.zip` e recuperação em bootloop **não foram exercitados**. Até existir caminho de restauração sem Android ou decisão explícita do proprietário informada sobre risco, NÃO realizar novo flash. Preparar pacote de instalação supervisionada é permitido; declarar `PRONTO_PARA_FLASH` sem isso é proibido.

## Se houver interrupção de créditos

Não abandonar artefatos sem registros. Fechar `ENTREGA_ROM_05/PROGRESSO.md`, `NEXT_TASK.md`, `gates.json`, hashes e commit/push somente do versionável. Qualquer arquivo faltante é `NÃO_GERADO`, sem criar SHA de fantasia. Não prometer instalação posterior automática. A nova conta Claude deve continuar do último ponto provado.
