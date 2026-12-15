# Pipeline de imagem e USB — operacao guiada, nao flash autonomo

1. Verificar SHA original `.img`, `/system/bin/gocsdk_xr829`, APK versionCode e signer. Gerar patch offline da copia via script, confirmar hash novo; nunca editar original.
2. Executar recipe builder 1.0 (a implementar segundo DOMINIOS/10) -> injetar na copia ext4 -> fsck -> reextrair `/bin/gocsdk_xr829` e `/build.prop` -> medir SHA original/novo e provas de metadado.
3. Gerar `1_TESTE_nao_grava_1.0.0.zip` com verificador somente leitura; `2_INSTALAR_rom_1.0.0.zip` que grava apenas /system; `3_RESTAURAR_original.zip`. Assinatura whole-file conforme NWD recovery ja validado. Inspecionar scripts de update para identidade de hardware e caminho da imagem em USB. Copiar imagem para caminho `usbhost` real do recovery, nao assumir POSIX/Windows.
4. SHA256SUMS de `.img`, ZIPs e APK; backup `ROM_08` original em outra unidade. Ejetar USB, reinserir, stage verify outra vez.
5. **Com carro parado e energia firme, operador presente**: teste nao grava -> instalar -> aguardar boot/telefone/OBD, capturar fotos e logs. Nao executar script que flasha automaticamente assim que o arquivo aparece. O 308OS so conduz a recuperacao/diagnostico depois que Android sobe.
6. Se travar: conferir caminho de restore ao original, entrar recovery por metodo historico da central (nao inventar tecla/combinação sem registro) e usar pacote de retorno da unidade isolada.

Para o Claude: scripts 0.9 `stage_09.py` e `update-binary.sh` sao a fonte da CLI e assinatura; nao inventar argumento `--nativeexp-approved` como existente antes de implementar. Provar que 3_RESTAURAR grava SHA `ed8562d8..` e nunca candidata.
