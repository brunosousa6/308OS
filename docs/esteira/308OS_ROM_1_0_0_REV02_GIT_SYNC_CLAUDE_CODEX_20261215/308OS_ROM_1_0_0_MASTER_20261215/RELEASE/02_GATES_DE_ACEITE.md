# Gates de aceitaçao — RC experimental vs Final 1.0.0

| Gate | Assunto | Gate para RC | Gate para FINAL |
|---|---|---|---|
| G0 | Repo limpo/versao | branch+SHA/testes de base | commit/tag fechado CI verde |
| G1 | Patch GOC | original SHA+janela+emulacao | re-leitura img+boot+SPP campo 20 reconexoes |
| G2 | OTA | pacote assinado+verify/restore | sistema inicia+rollback foi ensaiado ou limite registrado/aceito |
| G3 | Audio | undo completo+perfil atomic+JVM | 5 boots, 4 fontes, chamadas/re, som confirmado |
| G4 | Wheel | 100/350/600ms resolvidos codigo e replay | 100 simples+40 duplos em campo, sem dupla acao |
| G5 | Blackbox | ring/export testado offline | 1 incidente real+1 export verificado |
| G6 | Connect | HFP/A2DP/SPP/AA estados corretos em mock | conectado vs stale verificado no carro |
| G7 | Trips | regressao de 42 viagens/sem duplicidade | 2 janelas OEM, zero retroedit, rollbacks |
| G8 | CAN reset | descoberta em andamento | opcional: desabilitado se sem prova |
| G9 | Relogio | pesquisa | opcional: desabilitado se sem prova |
| G10 | Eletrica | pesquisa | opcional: sem grafico falso se sem prova |
| G11 | UX | AVD 1024x600 + modos | central fisica com AA/re e fonte grande |
| G12 | Saude do sistema | CPU/mem/log estavel | 60min OBD, 30min AA, sem ANR/crash |
| G13 | Privacidade | Blackbox redaction | sample ZIP sem dados pessoais |
| G14 | Preservar criticos | testes de fake re/call | Camera re, chamada HFP, volume, mute, volante nativo |

Status legal: `NOT_RUN` != `PASS`; `SIMULATED` != `FIELD`. Se um P2 nao tiver evidencia, feature OFF e nao bloqueia G0..G14 core. Se G1/G3/G4/G14 falhar em campo, nao tag final: RC posterior. O usuario autorizou RC experimental; isso nao altera a regra de dizer verdade.
