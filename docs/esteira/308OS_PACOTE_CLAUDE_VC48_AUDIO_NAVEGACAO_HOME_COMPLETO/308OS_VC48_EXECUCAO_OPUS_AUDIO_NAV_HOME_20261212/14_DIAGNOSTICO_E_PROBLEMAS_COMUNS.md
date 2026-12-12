# 14 — Troubleshooting: quando a implementação parece correta mas não funciona

## A. Após reboot, perfil volta aos defaults

1. Coletar `Settings.System` na ordem: ANTES do desligamento, logo ao iniciar Android, na primeira abertura da NWD, e 20/40/60s depois (tempo em cada linha).
2. Se Settings mudou de bom para defaults **antes** do 308OS: NWD/MCU sobrescrevendo. Ponto de restauração precisa esperar estado estável.
3. Se Settings permaneceu correto mas som físico mudou: HAL/IC ou fonte de áudio provavelmente inicializado com defaults. Não force repetir tx6 em loop; obter áudio real e logs da rotina nativa.
4. Se `arm_ctrl_ic != 1`, no modelo atual tx6 deve ser recusado. Abrir `AUDIO_NATIVE_PATH.md`; não contornar guarda.
5. Se ajustes de 10 bandas lidos como `dsp_eq_*`: são observação, não equivalem aos 31 pontos da referência. `tx31` permanece proibido.
6. Se `mineStore` não carregou após reboot: verificar fingerprint e SharedPreferences; dados da origem do APK podem mudar após atualização. Migrar com segurança apenas quando compatibilidade comprovada.
7. Se sistema aplica e NWD reverte 30s depois: marcador `APPLIED_PUBLISHED` era temporário, não persistência. Precisamos mecanismo de evento/stability, não retentativa infinita.
8. Se dois processos da Shell existem após `install -r`, resolver O-08 sem permitir segundo writer. Fazer a checagem manual prescrita no repositório; não matar processos da NWD.

## B. Mini-seta não aparece

1. AA conectado? Sim/Não.
2. Rota ativa? Confirmada no telefone/AA?
3. `AapNavigation.process` recebeu NEXTTURNDETAILS ou INSTRUMENT_CLUSTER_NAVIGATION_STATE?
4. `AapNavigationHelper` publicou manobra rica e não apenas legenda?
5. `AaEngineService` encaminhou para AIDL? Versões compatíveis do processo `:aa` e Shell?
6. `EmbeddedAaProjection` recebeu pelo bind de geração correta?
7. `NavigationUiPolicy` aceitou TTL/freshness/sessão?
8. `CockpitVehicleStage` em primeiro plano? ré/chamada ocultando a seta?
9. Se não houver tipo real: texto `Navegação ativa`, sem direção falsa.

## C. Waze no telefone mas sem radar gráfico

- Confirmar que a navegação no Waze funciona na projeção AA e que os alertas sonoros estão habilitados no próprio Waze.
- Checar se `AapNavigation` publica próxima manobra; isso NÃO significa ter aviso de radar.
- Sem evento público/AA explicitamente com câmera/limite, não há fonte. Não fazer reconhecimento de tela, gravação de áudio ou scraping de dados privados.
- `NotificationService` do 308OS observa somente notificações locais à central. Não traz notificações do Waze instalado no telefone pela sessão AA.
- Se houver evento de limite/speed camera REAL no futuro, exigir contrato de origem, distância, validade, juridisdição e teste de replay antes de exibir.

## D. Card AA fica preto ou some no dividido

- Preservar correção vc47 para `AaSurfaceView.gatherTransparentRegion()` e topo oculto no dividido.
- Testar transições AA minimizado→split 75/25→full→Home→ré→retorno. A tela SurfaceView não pode sobrepor a seta ou o card de viagem.
- Não permitir que seta crie uma SurfaceView adicional. Usar View(Canvas) simples no centro da Home.

## E. Layout 1024×600 corta textos

- Validar altura realmente útil: shell header ~60dp, dock ~68dp, insets/padding e 3 colunas.
- Overlay de seta usa somente o espaço existente ACIMA do veículo, sem reservar mais uma faixa inteira.
- Reduzir microtextos mantendo rótulos de status necessários (origem/estaleidade), não simplesmente fazer `GONE` em erros.
- Conferir `docs/field/VC43_CORTES_TEXTO_20261211.md` e reproduzir casos ainda presentes.

## F. Testes só passaram em emulador

- Registrar `PASSOU_AVD`, jamais `PASSOU_CAMPO`.
- Capa/progresso e NAV precisam de sessão AA USB real para confirmação física.
- Autorestore físico exige ouvir no carro parado, com condições reais de ré, chamadas e reinício.
- ROM 0.8 continua base. Não executar flash por iniciativa dos agentes.
