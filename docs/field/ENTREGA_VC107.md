# ENTREGA_VC107 — o que mudou, o que testar, como desligar e como voltar

19/12/2026. Offline: nada foi instalado na central. Resultado de campo só o Bruno marca (simulado nunca vira FEITO_CAMPO).
Roteiro completo: `docs/field/ROTEIRO_VISITA_2.md`. Decisões: `docs/decisions/DECISOES_RODADA_AUTONOMA_20261219.md`.

| APK | Arquivo | SHA-256 | O que é |
|---|---|---|---|
| NORMAL | `107_launcher_36dfae0246c2.apk` | `36dfae0246c245dcfe5aed1b31789271ca412efdc8e916cd2cba0412d43226a3` | vc107, funções novas **desligadas** de fábrica |
| TESTE | `107_launcher_TESTE_2bf83ca18ee4.apk` | `2bf83ca18ee468148ae160e1a43564ff1a4354985b0230c6141ac5896656d92b` | vc107 `1.1.0-onda2-teste`, tudo **ligado** de fábrica, inclusive chamadas pelo PhoneStatus |

Mesma assinatura, mesmo applicationId, mesmo versionCode 107. Troca nos dois sentidos com `adb install -r` (o script 14 recusa versionCode igual; use `adb` direto, com o dono presente). O TESTE só muda os padrões de fábrica: as travas (modo real, só parado, ACC, consentimento da Trip) continuam iguais. Valor que você já gravou em Ajustes vale mais que o padrão.

## 1. O que mudou desde a vc105

| Card | O que mudou | Estado |
|---|---|---|
| C31 | Troca de aba sem layout durante a animação (vc106). | F18 segue REPROVADO até remedir no carro |
| C46 | Caixa CAN ganhou o cartão "Eventos que abrem a tela CAN da NWD": tecla 0x20 e aviso 0x3F, últimos 10, só na memória. Roteiro de causa em `docs/field/C46_ROTEIRO_CAUSA.md`. | Testar no carro |
| C44(b) | **ROM, não APK.** A receita 1.1 aceita só o `CanAllInOne.apk` original em `system/config/app/.app/` (SHA-256 `5d5eb076…87a1`). Testes negativos feitos. | Nada gravado. A ROM é sua (C28) |
| C22 / C23 | Radares com a base Pardal (ODbL) lida do cartão (`308os/radares`). Faixa na Home e sobre o Android Auto embutido; bipe. Silêncio abaixo de 20 km/h. Preparar a base no PC: `tools/radar_pack.py`. | Chave `radar_enabled` |
| C11–C13 | Ponte com o celular pelo KDE Connect (Wi-Fi/hotspot), tela Celular (parear, testar, esquecer). Permissão INTERNET no manifesto (D1), nos dois APKs. | Chave `phonelink_enabled` |
| C14–C16 | Cartão do WhatsApp na Home (layout V3): parado mostra o texto, andando só nome e "N novas". Botão Ouvir (voz do sistema). Frases prontas só parado. Responder por voz abre o Android Auto. | Chaves da tela Celular |
| C17 | Bateria do celular na barra de cima. Aviso de celular esquecido ao desligar o ACC. | Aviso só no TESTE |
| C38 | Leitura da BSI (lista fechada da ADR-026, só parado). Sem o cabo PSA DIAG diz "aguarda cabo PSA DIAG" e não envia nada. | Chave `bsi_enabled` |
| C41 | Botão "Atualizar Trip e autonomia" na Caixa CAN: só `FD 04 8F 33/34/35`. | Chave `trip_query_enabled` |
| C21 | Sem mudança no app. As 3 correções do Open Headunit já estavam na base ou não se aplicam. | Fechado |
| TESTE | Interruptor de build `-Pteste308=true`. | Só liga padrões |

## 2. O que testar em cada tela

| Tela | Passo | Passa se |
|---|---|---|
| Início (Home) · cartão WhatsApp | Ponte ligada e celular pareado. De outro número, mandar um WhatsApp. Olhar parado. Depois, com o passageiro, andando. | Parado: nome e texto. Andando: só nome e "N novas". Ré: nada. Chamada tem prioridade. Nada de nome ou texto no logcat |
| Início · chip de radar | Radares ligado, base no cartão, GPS com sinal. Passar a mais de 20 km/h por radar conhecido. | Faixa âmbar "Radar 60 km/h · 190 m"; vermelha "REDUZA"; bipe; nota "Base comunitária Pardal (ODbL) · siga a placa" fixa. Some na ré. Silêncio abaixo de 20 km/h. Aparece também sobre o Android Auto |
| Início · barra de cima | Celular pareado conectado. | "Celular 64% · carga · 3 min". Atenua após 5 min sem dado e some após 1 h |
| Celular (Ajustes › Avançado › "Abrir a tela Celular") | Parado: Parear, conferir o código de 8 caracteres, Testar, Esquecer (2 toques). | Estado em português claro; o celular toca no Testar; Esquecer apaga tudo |
| Celular · Ouvir e frase pronta | Parado: Ouvir uma mensagem. Tocar numa frase pronta. | Voz sai e o som volta ao normal (ré interrompe). "Enviada ao celular" e chega 1 vez no WhatsApp. Sem voz pt-BR o botão vira "Abrir no Android Auto" |
| Carro › Caixa CAN · eventos | Parado, ligado. Tocar 3 vezes a haste do computador de bordo, anotando a hora. | Uma linha `Tecla 0x20` por toque, a menos de 1 s da hora anotada. A NWD abre a tela CAN logo depois. 0x3F = aviso do painel (anotar o que o painel mostrava). Log da NWD desligado = sem evento, e isso não prova que o quadro não veio |
| Carro › Caixa CAN · botão Trip | Parado, ACC ligado. "Atualizar Trip e autonomia" (2 toques em 5 s). Uma tentativa. | Exige NWD CanAllInOne 26.10.30A, parado, ACC, sem ré, sem chamada, Binder vivo e `canapp_debug=1` (RX observável). Com tudo: "Enviado. Aguardando…" e depois "Caixa respondeu" (cartões 0x33/0x35) ou "Enviado, sem confirmação". Sem alguma condição: "Não enviado: <motivo>" (ex.: `canapp_debug = não lido (precisa ser 1)`, "carro em movimento", "ACC desligado") ou "SIMULADO: nada foi enviado". Recusa é resultado válido. No logcat, só 3 quadros em até 10 s |
| Navegar | Abrir **uma vez** (a permissão de localização só é pedida aqui). Aceitar. Ver a nota da base. | Nota com data da base, nº de radares e atribuição Pardal/ODbL. Base com mais de 180 dias: "ATENÇÃO". Base ausente ou recusada: diz o motivo, sem aviso na Home |
| Ajustes › Avançado · Leitura da BSI (e Painel/tanque) | Ligar a leitura. Abrir o Painel. | Botão mostra "ligada · aguarda cabo PSA DIAG". Nada é enviado à BSI. O tanque segue "calculado". Esperado: **sem cabo, só isso** |
| Troca de abas (F18) | 20 trocas rápidas, terminar na Mídia; depois com o Android Auto ativo. Medir pelo PC (passo 1a e 5d do roteiro). | p99 ≤ 32 ms; termina opaca na Mídia; zero "layouts durante a animacao" no logcat; com o AA, troca direta |

## 3. Como desligar cada função

Padrão do NORMAL = desligado. No TESTE = ligado. Para voltar ao NORMAL "limpo", instale o NORMAL por cima e desligue o que você mexeu (valor gravado vence o padrão).

| Função | Chave | Onde desligar |
|---|---|---|
| Ponte com o celular (derruba tudo do C11–C17) | `phonelink_enabled` | Ajustes › Avançado › "Celular (ponte)", ou topo da tela Celular |
| Ouvir | `phonelink_voice` | Tela Celular › "Ler a mensagem em voz alta" |
| Celular esquecido | `phonelink_forgotten_alert` | Tela Celular › "Avisar se o celular ficou no carro" |
| Texto só parado | `phonelink_text_parked` | Tela Celular › "Mostrar o texto só com o carro parado" (padrão ligado nos dois) |
| Frases prontas | `phonelink_replies` | Esvaziar os campos na tela Celular, ou desligar a ponte |
| Radares | `radar_enabled` | Ajustes › Avançado › "Radares (base offline)". Para apagar a base: apagar `308os/radares` do cartão |
| Caixa CAN ao vivo e eventos 0x20/0x3F | `canbox_enabled` | Ajustes › Avançado › "Caixa CAN (somente leitura)" |
| Botão Trip | `trip_query_enabled` | Ajustes › Avançado › "Consulta Trip e autonomia". Na hora: "Parar consultas (até reiniciar o app)" |
| Leitura da BSI | `bsi_enabled` | Ajustes › Avançado › "Leitura da BSI…" |
| Tanque calculado | `tank_enabled` | Ajustes › Viagens › "Tanque calculado" |
| Aviso de manutenção na Home | `diary_home_enabled` | Ajustes › Avançado › "Aviso de manutenção na Home" |
| Chamadas pelo PhoneStatus (C18/C19) e trava do esquecido (`ACC_OFF_PROVEN`) | constantes de build | Sem botão. Só instalando o NORMAL (`adb install -r`) |
| Permissão INTERNET | manifesto | Sem botão; só com a ponte desligada ela não abre socket |

**TESTE:** na tela Celular, "Ler a mensagem em voz alta" e "Avisar se o celular ficou no carro" já nascem ligados e o rótulo mostra "ligado" (corrigido antes do build vc107).

## 4. Como voltar para a vc105

1. Backup do app antes de tudo (passo 0 do roteiro): `app_inicio.tar` + `backups/app_<data>_pre_vc107/app_bkp.tar`, md5 igual no PC.
2. `adb -s <ip:5555> uninstall br.os308.shell` (tira só a atualização de /data; volta o vc103 do /system). Versão menor não instala por cima.
3. `pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell -Apk backups/apk/105_launcher_04a29ec5ec1b.apk -Serial <ip:5555>` (`-DryRun` antes). Para o LAB que o carro tinha: `backups/apk/105_launcher_LAB_phonestatus_270d62315cbe.apk`.
4. **Dados do app podem se perder** na desinstalação (ajustes, perfil, tema, ponte pareada). Há o backup: restaurar o `app_*.tar` pelo procedimento de 18/12, só se você quiser.
5. Só voltar do TESTE para o NORMAL **não** precisa disso: `adb install -r 107_launcher_36dfae0246c2.apk`.

## 5. Decisões que tomei sozinho

- ADR-023 a 027 copiadas do pacote REV02 para `docs/decisions/` (os cards as citavam e faltavam).
- APK TESTE com mesma assinatura e versionCode do NORMAL, tudo ligado só no build: troca por `install -r`.
- C21 fechado sem porte: os 3 commits já estão na base ou não têm chamador no motor.
- C44(b): imagem com `root:root 0644`; o `update_config.sh` refaz `system:system 777` no boot.
- Commits por card nos arquivos compartilhados (Prefs, SettingsScreen, MainActivity, Manifest) no último card que os toca; commits intermediários podem não compilar sozinhos, o HEAD final compila.
- C12 com 1 thread de enlace + threads curtas, para o relógio de 60 s não travar.
- C41 abre envio real só para o trio FD 04 8F 33/34/35 (identidade NWD por versionCode + certificado); o catálogo volta a SIMULADOR sem essa exceção.
- C14 só no layout V3 (o Clássico fica sem cartão).
- C15 com a voz do sistema (TextToSpeech): única sem biblioteca nem rede.
- C17 aviso de celular esquecido só no TESTE: ACC=0 não foi provado em campo.
- Interruptor `-Pteste308=true` liga as 9 chaves, `PHONE_STATUS_ENABLED` e `ACC_OFF_PROVEN`; as travas ficam fora.
- C23 silencia abaixo de 20 km/h e mantém o GPS ligado com velocidade desconhecida.

## 6. Bloqueados e limites

| Item | Por quê |
|---|---|
| C23 receptor de Android Auto externo | Exige SYSTEM_ALERT_WINDOW; não foi pedido |
| C17 celular esquecido | Só no TESTE; ACC=0 não provado (F08) |
| C41 outros botões | Só depois da sessão do C40 (comando aprendido) |
| C38 BSI | Sem cabo PSA DIAG; sem F20/C37 |
| C44 foto do CAN TYPE SET (16176699) | Só no carro (passo 4 do roteiro) |
| F05 celular real em casa | Continua com o Bruno |
| C28 ROM | É do Bruno; nada de ROM nesta rodada |
| Provas do APK | Fechamento 19/12: Python 1159 OK (8 pulados), JVM app + aaengine verdes no build NORMAL, pwsh 264/264, lint 0 erros (CANDIDATA.md). A suíte JVM roda no modo NORMAL: no TESTE, 14 testes que afirmam "nasce desligado" não valem por desenho. Medidas são de emulador, não de campo. |
