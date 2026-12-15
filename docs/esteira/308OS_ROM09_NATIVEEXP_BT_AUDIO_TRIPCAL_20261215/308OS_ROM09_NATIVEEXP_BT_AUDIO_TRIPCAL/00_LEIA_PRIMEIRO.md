# 308OS - ROM 0.9 NATIVE-EXP + Audio + Trip A / consumo

Data da diretiva: 2026-12-15. Projeto: https://github.com/brunosousa6/308OS
Baseline consultada: main d27f55a9a6c869beb0a2c0d920f57d363f23fb20.

## Decisao do proprietario nesta fase

1. ESTA AUTORIZADO construir e instalar ROM EXPERIMENTAL com o patch do daemon Bluetooth NWD `gocsdk_xr829`. Nao confundir autorizacao de EXPERIMENTO com prova de campo. Manter isso explicito nos manifestos.
2. Corrigir os problemas funcionais indicados no 308 Audio: Desfazer completo, consistencia dos perfis nativo/DSP/boot, leitura de estado ativo, comportamento de bypass, restauracao ao ligar.
3. ESTA AUTORIZADO usar consultas ativas pela interface NWD/Raise e investigar comando CAN real para zerar Trip A a cada nova viagem. O alvo e APENAS Trip A. Trip B e historico do 308OS nao podem ser zerados nem alterados pelo comando.
4. Usar a media OEM de Trip A e, quando valido, o consumo instantaneo original como referencia para calibrar as estimativas `SpeedDensity`. Sem inventar dados ou unidades.
5. O usuario conhece e aceita os riscos experimentais. Nao reabrir debate sobre 'ser conservador'. Implementar controles objetivos: identificar hardware, guardar original, checar hashes, ensaiar rollback, testar/medir e registrar resultados.

## Estado real inicial

- Main: d27f55a (15/12/2026). Antes de comecar, `git fetch origin` e confirmar estado LOCAL; nao sobrescrever trabalho em andamento.
- Em campo documentado: ROM 0.8 + APK vc50 (0.14.8-alpha). Candidata offline: ROM 0.9 COMPAT com APK vc51 (0.15.0-alpha); USB preparado. Nao assumir que vc51 esta instalada.
- Bug BT identificado no codigo ARM, reproduzido por emulacao Unicorn da funcao `sub_104f0`. Patch de passe duplo ja existe em LAB, nao em ROM instalavel.
- CI do commit d27f55a: jobs Android/PowerShell OK; Python 1 falha conhecida `test_leitor_via_wsl` (1.036 testes; 70 skips).
- A ROM original NWD e os binarios, backups e APKs reais ficam FORA do Git e existem somente no computador de desenvolvimento: validar arquivos locais.

## Entrega obrigatoria

A. NOVA ROM `7.1-0.9-nativeexp` (ou revisao posterior, sem confundir com compat):
   - `/system/bin/gocsdk_xr829` realmente ALTERADO no system.img, comparado com original, com diferenca APENAS na janela do patch que passou em emulacao;
   - APK release ARMv7 versionCode >51, incorporando as correcoes de Audio e o piloto Trip A/calibracao;
   - imagem 2 GiB verificada, SHA-256, original preservado, manifestos de proveniencia; pacotes `1_TESTE`, `2_INSTALAR`, `3_RESTAURAR_original`, `SHA256SUMS` e verificacao de pendrive depois de reconectar;
   - nao alterar boot, recovery, MCU, carconfig, propriedades de identificacao de hardware, sistema de freios ou ECU.
B. Audio corrigido e testado (ver 03_AUDIO).
C. Calibracao pela media OEM Trip A ligada a `FuelMeter` e `CalibrationLedger`, com tests de origem/idade/cobertura (ver 04_CALIBRACAO).
D. Reset de Trip A via comando NWD/CAN *apenas quando o payload real estiver comprovado*, com teste de efeito. Se nao for encontrado no prazo de trabalho, entregar piloto de reset manual documentado + calibracao por deltas e deixar `RESET_CAN` inoperante; isso NAO deve impedir entregar a ROM Bluetooth corrigida.
E. CI verde, manifestos, roteiro de campo e relatorio final com o que foi testado em simulacao versus carro.

## Restricoes de engenharia (nao sao bloqueio do experimento)

- Nao interpretar `FD 04 8F 34 C7` como reset: e consulta do quadro 0x34, e nao alteracao da Trip A.
- Nao fabricar um ID CAN PSA, uma mensagem de reset, valor de consumo ou um 'sucesso' baseado so no retorno do Binder.
- Nao escrever um byte aleatorio no ELF so para mudar o SHA. O hash do patch de 30 bytes documentado pode coincidir com o artefato lab: permitir exatamente aquele hash SOMENTE na politica `nativeexp` com evidencias e aprovacao do experimento; nao remover os guards globais.
- Nao mexer nos controles criticos do veiculo. Escritas experimentais apenas no alvo catalogado da Trip A e no firmware BT da central.
- Nao zerar a Trip A com o carro em movimento, em chamada, em re ou sem confirmar uma nova viagem; nao fazer loop de resets.
- Nunca enviar comandos CAN arbitrarios vindos de texto/UI.

Leia em ordem: `01_PROMPT_MESTRE.md`, `02_PATCH_BLUETOOTH.md`, `03_ROM_NATIVEEXP_BUILD.md`, `04_AUDIO_NATIVO.md`, `05_CALIBRACAO_OEM.md`, `06_RESET_TRIP_A_CAN.md`, `07_TESTES_GATES.md`, `08_CAMPO_RELEASE.md`, `09_FONTES_E_DECISOES.md`.
