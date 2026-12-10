# Boletim de compatibilidade — ROM 0.5 candidata (2026-12-10)

Estados: **PASSOU_OFFLINE** (JVM/Python/estático) · **PASSOU_AVD** (emulador API 25) · **NÃO_TESTADO_CAMPO** · **FALHOU**.

| Área | Estado | Evidência / observação |
|---|---|---|
| Boot, partições boot/recovery/carconfig/MCU | NÃO_TESTADO_CAMPO | a 0.5 só troca a `/system` (receita: add_app, add_file, 2 set_prop); boot/recovery/carconfig/MCU intocados por construção |
| HOME = 308 OS (`persist.nwd.launcher.default`) | PASSOU_OFFLINE | receita + `Receita05` test; na 0.4 já funcionou na central |
| Pacotes NWD (rádio, GOC Bluetooth, câmera de ré, CAN app, telefone) | PASSOU_OFFLINE | allowlist OK, `content=OK` (nenhum arquivo NWD alterado), controle negativo reprova mutação |
| OBD (ELM327 novo, A5) | PASSOU_OFFLINE | transporte/agendador/whitelist sem mudança; só leitura de capacidades. Estabilidade de horas: NÃO_TESTADO_CAMPO |
| Raise / Trip A/B | PASSOU_OFFLINE | replay da captura real de 06/12; recepção ao vivo: NÃO_TESTADO_CAMPO (foto mostrou "sem quadro Raise") |
| Perfil CAN (Info Car) | PASSOU_OFFLINE | só leitura; leitura pelo UID do app na central: NÃO_TESTADO_CAMPO |
| Áudio, volume, mudo, teclas de volante, ré, chamadas | PASSOU_OFFLINE | nenhum comando novo para MCU/I²C/teclas (`test_rom05_readonly`, `KeyEventReceiverSafetyTest`); som físico: NÃO_TESTADO_CAMPO |
| Android Auto | NÃO_TESTADO_CAMPO | sem mudança no `:aaengine` (caminho congelado) |
| UI 1024×600 | PASSOU_AVD | contraste ≥ 4,6:1 (cálculo) e encaixe com texto de pior caso no AVD; tela física e brilho real: NÃO_TESTADO_CAMPO |
| Tema salvo na central | atenção | `theme.json` salvo mantém as cores antigas até "Restaurar padrão" |
| Relógios (viagens, idades) | PASSOU_OFFLINE | testes com hora civil 2026, saltos ±1 h, reboot; RTC real da central: NÃO_TESTADO_CAMPO |
| Histórico de viagens (29 / 198,9 km) | PASSOU_OFFLINE | schema intacto; nenhuma migração; testes só com repositório em memória |
| Recuperação com Android que não inicia | **BLOQUEADO** | G14: não homologada → NOVO FLASH PROIBIDO |
