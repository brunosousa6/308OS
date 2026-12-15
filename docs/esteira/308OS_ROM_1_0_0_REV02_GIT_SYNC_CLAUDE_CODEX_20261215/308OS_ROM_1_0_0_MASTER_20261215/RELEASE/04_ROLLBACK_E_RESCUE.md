# Rollback, resgate e retorno a 0.8

### Artefatos de retorno
- system ORIGINAL da central SHA `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49`.
- ROM 0.8 instalada anterior SHA de candidata `96a64a1b17f1098aeb4644fcfd7b74ebaffc84da3844fa7da65131976233a796` conforme `docs/rom09/CLEANUP_20261215.md`; rehash da copia fisica antes de usar.
- `3_RESTAURAR_original.zip` assinado e relido; 0.8 pacote em USB separado; backups `boot/recovery/partitions` ja capturados.

### Incidentes e decisoes
GOC crash / telefone sem audio / sem OBD por >10min apos reboot, CAN falhando em setores criticos, camera re ausente, loop de launcher: capturar blackbox/log se possivel, desligar funcao nova, retornar ao pacote de ROM anterior conforme roteiro de recovery existente. Se Android nao sobe, nao continuar ADB; o acesso sem Android ainda nao foi demonstrado, consultar hardware e logs de boot/caminho recovery. **Nao afirmar que e possivel resgatar automaticamente**.

### Mapa
`PRECHECK` -> `TESTE_ZIP` -> `WRITE` -> `VERIFY_BOOT` -> `VERIFY_HARDWARE`; se falha -> `ROLLBACK_PENDING` -> `ORIGINAL` -> `POSTMORTEM`. Registrar serie da central, hash do package, fotos, situacao de energia, resultados BT e CAN. O usuario autorizou o risco de instalar RC, mas nao autorizou apagar backups ou dar como recuperavel algo nao provado.
