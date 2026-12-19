# Decisões — rodada autônoma 1.1.0 REV02 (2026-12-19)

Formato: o que · por quê · como desfazer. "Bruno" = decidido pelo usuário; "Claude" = decidido na rodada.

## Do Bruno (19/12)
- D1 = sim: permissão INTERNET para a ponte com o celular (ADR-023) · a ponte KDE Connect usa a rede local · remover a permissão do manifesto e desligar a ponte.
- D3 = sim: radares com a base Pardal, ODbL, atribuição na tela (ADR-025) · base offline aberta · apagar a base do cartão; função desligada de fábrica.
- D5 = sim, só código: leitura da BSI pela ADR-026, lista fechada, só parado · sem cabo PSA DIAG a função fica desligada · desligar em Ajustes.
- D6 = sim, só o provado em campo: botão "Atualizar Trip e autonomia" com FD 04 8F 33/34/35 (ADR-027) · comando aprendido só depois da sessão do C40 · desligar em Ajustes.
- C44(b) = sim: receita 1.1 aceita só o CanAllInOne.apk original em system/config/app/.app/, SHA-256 5d5eb076… fixo · tirar a entrada da receita.
- D4 = adiar: troca de assinatura só como plano e roteiro.
- C21: clonar o Open Headunit em C:\308OS_ext\open-headunit (rede liberada só para isso).

## Da rodada (Claude)
- ADR-023 a ADR-027 copiados do pacote REV02 para docs/decisions/ · eram citados pelos cards e não estavam no repositório · apagar as cópias.
- APK TESTE vc107 = mesmo applicationId, mesma assinatura e mesmo versionCode do normal, com tudo ligado só no build · permite `adb install -r` nos dois sentidos · instalar o normal por cima.
- C21 fechado como FEITO_TESTE sem porte · os 3 commits já estão na base ou não têm chamador no motor USB · reabrir se o app passar a gravar posição (#1454)
- C44(b) imagem com root:root 0644 em vez de system:system · inject_plan exige uid/gid 0 e o update_config.sh faz chown system:system + chmod 777 no boot · mudar a regra do inject_plan
- Commits por card com arquivos compartilhados (Prefs, SettingsScreen, MainActivity, Manifest) no último card que os toca · cards rodaram em paralelo nos mesmos arquivos · commits intermediários podem não compilar sozinhos; o HEAD final compila e passa
- C12 com 1 thread de enlace + threads curtas (não 1 thread só) · PhoneLink.run bloqueia e impediria o relógio de 60 s · voltar a 1 thread se o PhoneLink ganhar leitura não bloqueante
- C41 abre envio real só para o trio por exceção nominal (RealModeGate.tripButtonPermission) e identidade NWD por versionCode + certificado · D6 autoriza só o provado em campo · VehicleCommandCatalog.DEFAULT volta a SIMULATOR_VERIFIED e remover tripButtonPermission
- C14 só no layout V3 (Clássico sem cartão) · slot existente de Minha viagem · portar para o Clássico se pedido
- C15 com TextToSpeech do sistema (D2 em aberto) · única voz sem biblioteca nem rede · trocar o motor de voz em MessageSpeaker
- C17 aviso de celular esquecido ligado só no APK TESTE · ACC=0 não foi provado em campo e o Bruno avalia no carro · constante ACC_OFF_PROVEN volta a false
- Interruptor de build -Pteste308=true (BuildConfig.TESTE_308) liga de fábrica as 9 chaves da esteira 1.1, PHONE_STATUS_ENABLED e ACC_OFF_PROVEN; guardas (RealModeGate, TX, BSI só parado, consentimento da Trip) ficam fora · um só código para NORMAL e TESTE, mesma assinatura e versionCode · build sem -P = NORMAL
- C23 silencia abaixo de 20 km/h (não 15) e mantém o GPS ligado com velocidade desconhecida · RadarAlertPolicy da referência usa MIN_KMH=20 e desconhecido não prova parada · mudar MIN_KMH na política
