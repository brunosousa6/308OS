# Nova tela: Conexoes 308OS

## Papel

Um gerenciador unificado: telefone/HFP, audio A2DP, adaptador OBD SPP, Android Auto USB e (se presente) rede Wi-Fi. Cada componente possui estado **independente**, proprietario de conexao, erro e acao autorizada. Nao confundir "pareado", "ACL conectado", "SPP ligado", "socket local aberto" e "PID respondendo".

## Wireframe 1024x600 (nao e screenshot)

```
+-----------------------------------------------------------------------+
| < Conexoes                         Bluetooth ON    AA USB conectado    |
+-------------------+---------------------------------+-----------------+
| DISPOSITIVOS      | CONEXOES ATIVAS                 | DIAGNOSTICO     |
|                   |                                 |                 |
| [fone] CELULAR    | Telefone: HFP conect.           | GOC: ativo     |
|  HFP  /  A2DP     | Midia BT: A2DP tocando          | ACL: 2 enlaces |
|  Conectado        |                                 | SPP inst. 0: OK |
|                   | [OBD] ELM327 OBDII              | SPP inst. 1: -- |
| [chip] OBD2       | Bluetooth SPP  /  PID: dados    | Socket: aberto |
|  SPP / ELM327     | Ultimo RPM: ha 2 s              |               |
|  Coletando        |                                 | [Ver registros]|
|                   | Android Auto: USB / conectado   | [Diagnosticar] |
| [Adicionar]       | [Abrir Android Auto]            | [Recuperar]*   |
+-------------------+---------------------------------+-----------------+
| * Recuperacao depende da condicao segura e de metodo comprovado.      |
+-----------------------------------------------------------------------+
```

Adotar estilo grafico do Cockpit V3, temas escuro/dia, foco horizontal 1024x600, textos acima de 13sp, alvos >= 48 dp, sem scroll para as conexoes ativas primarias. Analisar alternativa em que chamada ativa ocupe prioritariamente a coluna central.

## Estados que devem aparecer

**Telefone:** DESPAREADO, PAREADO, CONECTANDO, HFP_OK, CHAMADA_ATIVA, RECONECTANDO, INDISPONIVEL.

**Midia Bluetooth:** A2DP_CONECTANDO, A2DP_OK, TOCANDO, PAUSADO, SEM_AUDIO, INDISPONIVEL.

**OBD2:** DESCONECTADO, SPP_CONECTANDO, SPP_OK_SEM_DADOS, PID_OK, DADOS_VENCIDOS, TIMEOUT, SPP_PRESO, BLOQUEADO_EM_CHAMADA.

**AA:** USB_NAO_LIGADO, CONECTANDO, CONECTADO_MINIMIZADO, DIVIDIDO, TELA_CHEIA, ERRO.

## Botoes

- Celular: "Conectar telefone", "Desconectar" (confirma interrupcao se chamada), "Midia BT"; sem confundir com OBD.
- OBD: "Conectar", "Pausar", "Diagnostico", "Retomar"; quando SPP preso, nao oferecer loop infinito de reconexao.
- AA: "Abrir", "Dividir", "Minimizar" sem derrubar a sessao; status USB independente de HFP.
- Pairing: fase 0 mostrar lista de pareados (`BluetoothAdapter.getBondedDevices` com advertencia de ponte NWD) e redirecionar ao pareamento nativo quando necessario. Fase seguinte: usar scan/pair nativo por API NWD **somente apos engenharia reversa e testes**; nao simular pareamento apenas no banco do app.
- "Recuperar Bluetooth": mostrar o que sera afetado e exigir confirmacao quando metodo definido; comando nao habilitado sem bridge homologada. Nao religar o daemon em chamada, re ou condução.

## Arquitetura de UI

Reaproveitar `BluetoothScreen.java`, `BtDevicePrefs.java`, `BtPresence.java`, `BtAutoReconnect.java`, `BluetoothTransport.java`, `ObdLink.java` e dados de `EmbeddedAaProjection`. Extrair um `ConnectionDashboardPresenter` puro (sem UI) que agrega observacoes com monotonic timestamps. Adicionar `ConnectionDevice` com `id` canonico e `role` PHONE|MEDIA|OBD|AA, e `LinkLayer` (HFP, A2DP, ACL, SPP_RFCOMM, SOCKET, OBD_PIDS, USB_AA). Nunca armazenar Bluetooth MAC integral nos logs exportaveis.

O telefone pode estar conectado mesmo quando o OBD esta SPP_PRESO. Exibir corretamente essa situacao.

## Testes

- Dois dispositivos simultaneos; telefone reconecta; somente OBD falha; SPP 0 aparece conectado sem socket; chamada durante OBD; AA sem BT; estado da NWD desconhecido; permissao ausente; BT desativado; reinicio do app.
- Teste de UI com dados simulados marcados SIMULADO; validar na central.
- O botao de emergencia nunca faz automaticamente `SppDisConnect` por indice indefinido.
