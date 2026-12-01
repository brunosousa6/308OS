# OBD-II por Bluetooth na K2001N: por que o RFCOMM do Android falha e o caminho SPP da NWD

Visita de 2026-12-01 (central em 10.170.112.34, usuário dirigindo; teste do passo 8b do runbook).
Classificação: **confirmado** (observado na central ou lido no código decompilado) · **provável** · **não verificado**.

## O que aconteceu
- APK com `BluetoothTransport` (SPP/RFCOMM do Android) instalado às 08:14 (SHA-256 `86EB4AD2…F22C`). **confirmado**
- Ajustes → adaptador pareado `OBDII (**:8D:C5)` → fonte OBD-II → status **`transport_error`** em poucos segundos. **confirmado**
- A thread `obd2-poll` ficou ociosa (`futex_wait`), sem a thread `obd-bt-watchdog`. Ou seja, cada tentativa falha **antes** de um `connect()` longo. Em 60 s de logcat detalhado não houve nenhuma linha da pilha Bluetooth do Android sobre RFCOMM. **confirmado**
- O texto exato do `detail` não foi lido: só aparece no Diagnóstico com o OBD como fonte ativa, e o usuário estava dirigindo com navegação. **não verificado**
- A fonte voltou para NWD CAN às 08:31 para registrar a viagem. **confirmado**

## Por quê
- O Bluetooth real da central é o `/system/bin/gocsdk_xr829` (pilha GOC, root, em `/dev/ttyS1` a 1,5 Mbaud; `docs/firmware/K2001N_HARDWARE_MATRIX.md`). O kernel não tem HCI UART para o Bluedroid. **confirmado** (processo e documentação anteriores)
- `/data/misc/bluedroid/` está **vazio**, sem `bt_config.conf`, ou seja, o Bluedroid não tem nenhum pareamento. Mesmo assim, `BluetoothAdapter.getBondedDevices()` lista o OBDII e os celulares. A lista vem da pilha GOC por um framework modificado. **confirmado** (vazio) / **provável** (mecanismo)
- `com.android.bluetooth` registra `Socket listen failed: 2` para o Nearby: os sockets do Bluedroid não funcionam. **confirmado** (log) / **provável** (vale para o RFCOMM cliente também)
- Conclusão **provável**: `createRfcommSocketToServiceRecord` nunca vai alcançar o ELM327 nesta central. Falta confirmar: (1) o `detail`; (2) se o TouchScan ou o `ai.metaverselabs.obdandroid` já conectaram a este adaptador **nesta central** (se sim, o framework mapeia RFCOMM e a hipótese cai).

## Caminho SPP da NWD (código decompilado de `com.bt.bc03`, sessão `nwd_re/session_20261127_121524_full`)
- Serviço `com.bt.bc03.BTService`, ação `com.bt.ACTION_START_SERVICE`, sem permissão no manifesto. O `onBind` devolve o `BTManager extends com.bt.BTFeature.Stub`. **confirmado** (código)
- Transações de `com.bt.BTFeature`: `registSppDataCallback`=40, `unregistSppDataCallback`=41, `SppConnect(String)`=47, `SppDisConnect`=48, `isSppConnect`=50, `SppSendData(byte[])`=51. Callback `com.bt.hd.link.SppDataCallBack.onSppDataCallback(byte[], int)`=1. **confirmado** (código)
- Comandos AT para o módulo (`AtPoundProtocalUtil`, a variante em uso: tags `nwdapp_AtPound…` no log): `VF<endereço>` conecta, `VG<índice>`+tamanho(1 byte)+dados envia, `VH<índice>` desconecta; indicações `SPC`/`SPD`/`SPS`. **confirmado** (código)
- **Armadilhas:**
  - `HdLinkManager.SppConnect(endereço)`, que é o que o Binder chama, **só registra no log e devolve true**: não envia `VF`.
  - O único emissor de `VF` é `HdLinkManager.connectDevice()`, que **não tem chamadores**.
  - O estado SPP é reportado junto do `mConnectHFPRemoteDevice`.
  - Na prática, o SPP sobe quando a GOC conecta o aparelho como dispositivo principal (`connectDevice_BC(BTDevice)`, igual à tela OBD de fábrica `com.nwd.factory.obd.AbsBtMatchFragment`, que filtra nomes com "OBD"/"VHM"/"CAR"). **confirmado** (código) / **provável** (comportamento)
- Consequência **provável**: usar o OBD pela pilha NWD **desconecta o celular** (HFP/A2DP) da central. Além disso, comanda o estado do Bluetooth da NWD (escrita), o que vai além do "somente leitura" e do "não ligar/desligar o Bluetooth" do runbook. **Exige ADR e decisão do usuário.**
- Formato do `BTDevice` (Parcelable) não levantado. **não verificado**

## Próximos passos
1. Com o carro **parado**: abrir a tela OBD de fábrica da NWD (`ObdMainActivity`), com o usuário olhando. É um teste sem código: mostra se a GOC alcança o OBDII e se o celular cai.
2. O adaptador foi comprado e pareado em 2026-12-01, e **nenhum app conectou a ele ainda** (resposta do usuário). Teste parado: abrir o TouchScan e conectar. Se ele ler rotação, o RFCOMM do framework funciona e a hipótese GOC cai; se falhar, ela se reforça.
3. Ler o `detail` do `transport_error` no Diagnóstico (OBD como fonte, carro parado).
4. Se o caminho GOC for o único: ADR "OBD via pilha BT da NWD" (troca do aparelho conectado, transações 40/41/48/50/51 e `connectDevice_BC`), com o usuário decidindo se aceita perder o celular no Bluetooth enquanto o OBD estiver ativo. Alternativa sem conflito: um adaptador ELM327 **Wi-Fi** (`TcpTransport` já existe).

## ATUALIZAÇÃO 08:46 — teste com o TouchScan (carro parado): a hipótese "RFCOMM do Android não funciona" CAIU
- O TouchScan (RFCOMM padrão do Android) conectou: `nwdbt` registrou `socket_listener server->client_fd`, `connect_spp <MAC> SPP instance 0 is Connecting` e `spp Connected`. O framework da NWD **encaminha os sockets RFCOMM do Android para o `gocsdk_xr829`** por socket local. **confirmado**
- Cerca de 15 s depois: `dm_sm_hci_simple_pairing_complete HCI_ERROR_AUTH_FAIL` → `SPP_CONNECT_IND result 0x16` → SPP desconectado. **confirmado**. Causa **provável**: pareamento/chave de enlace inválida (adaptador comprado e pareado hoje); a correção provável é parear de novo pelo menu Bluetooth da NWD (PIN típico do ELM327: 1234 ou 0000).
- Durante a tentativa do 308 OS (08:21) **não** apareceu nenhuma linha `socket_listener`/`connect_spp` no `nwdbt`: o nosso `BluetoothTransport` falhou **antes** de chegar ao socket local. Causa a descobrir pelo `detail` (não lido); suspeitas: a checagem `getBondState()`/`isEnabled()` com valores da camada GOC, ou exceção ao criar o socket. **não verificado**
- O caminho SPP por Binder (`com.bt.BTFeature`) e o ADR **deixam de ser necessários** se, depois de parear de novo, o TouchScan ler rotação.
- Próxima visita: (1) parear de novo o OBDII; (2) TouchScan → confirmar rotação; (3) 308 OS → fonte OBD-II → ler o `detail` no Diagnóstico e corrigir o `BluetoothTransport`.
