# Patch proposto ao principal (A2 / P2-06): ligar o perfil experimental por pref

Padrao DESLIGADO. O provedor ja expoe `setProfile(ObdScheduler.Profile)`; `VehicleApi.reloadObd()` e o construtor ja ligam `setSpeedSource` (cedido). Falta so a chave (Prefs/Ajustes sao do principal).

1. `core/Prefs` (ou onde ficam as chaves OBD): `public static final String KEY_OBD_LOW_LOAD = "obd_profile_can_010d_reduced";` (bool, padrao false).
2. `VehicleApi.reloadObd()`, logo apos `fresh.setSpeedSource(obdSpeedSource);`:
   ```java
   fresh.setProfile(prefs.getBool("obd_profile_can_010d_reduced", false) ? ObdScheduler.Profile.LOW_LOAD : ObdScheduler.Profile.BASELINE);
   ```
   e o mesmo no bloco do `obd0` do construtor (se houver `prefs` ali; senao basta o reloadObd).
3. Ajustes (opcional, rotulo "EXPERIMENTAL"): interruptor "OBD carga minima (010D so se o CAN falhar)"; chamar `VehicleApi.get().reloadObd()` ao mudar.
4. Ao ligar, coletar logcat de campo (`308os.obd` + `308os.obdraw`) e avaliar com `python tools/obd_goals.py LOG... --json --provenance campo` (o perfil declarado em `obd_conn profile=` e adotado). Condicao: C1 estavel (speedSample VALID real).
Nao tocar em ObdGuard nem fixar ATSP5/6.
