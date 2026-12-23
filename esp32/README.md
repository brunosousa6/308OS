# Leitor CAN do kit (REV04)

Firmware do leitor para ESP32-C6. Só escuta o carro e publica os sinais na rede local, no contrato v4. Ainda não rodou em placa nem no carro.

- Placa na IDE do Arduino: **ESP32C6 Dev Module**.
- `config.h`: `BANCADA 1` na mesa, **`BANCADA 0` no carro**. `PERMITIR_TRIP` fica em `0`.
- Pinos: módulo A (conforto) CRX 23 e CTX 22; módulo B (tomada OBD) CRX 21, com o 20 vazio; linha K (L9637D) TX 19 e RX 18.
- `TEM_PNEUS 1` precisa de partição maior: "Huge APP" ou "16M Flash (3MB APP/9.9MB FATFS)".
- Copiar `segredo_exemplo.h` para `segredo.h` e preencher. O `segredo.h` não vai para o Git.
- A lista de `/quadros` pode conter o chassi do carro: não publicar.
- `firmware_no_pc.py` compila a parte de montagem dos pacotes no PC, para conferir com o app.
