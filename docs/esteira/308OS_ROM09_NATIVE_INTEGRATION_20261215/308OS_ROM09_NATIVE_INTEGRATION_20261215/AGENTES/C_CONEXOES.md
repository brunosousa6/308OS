# Agente C — Tela Conexoes (Sonnet / esforco medio)

Reaproveitar `BluetoothScreen`, `BtAutoReconnect`, `BtDevicePrefs`, `BluetoothTransport`, `GocSppGate`, `EmbeddedAaProjection`. Criar `ConnectionDashboardPresenter` e UI propria com status separado PHONE(HFP), A2DP, OBD(SPP/socket/PID), AA(USB) e estados stale/stuck. 1024x600, 48dp, sem cortes. Pairing real via NWD por enquanto; nunca fingir que `Esquecer` local despareou no modulo. Nenhuma transacao nativa desconhecida. Testar tela e transicoes com modelo simulado identificado como tal.
