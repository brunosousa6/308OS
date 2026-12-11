# 308OS - Auditoria de GitHub, book vc41 e plano de correcoes para vc42

Data da auditoria: 11/12/2026. Repositorio: https://github.com/brunosousa6/308OS
HEAD observado: cb8b18e52149221a1e3e0b2a97276f0acd0fee67 (verificar ao executar). Book: 485aa6c (39 paginas; manifest de 11/12/2026 09:41; AVD 1024x600 API25, simulado).

## 1. Veredito e problemas P0

1. CI do HEAD vermelho: job Android falha no Lint (jobs de Python/PowerShell verdes); no commit anterior Python tambem falhou. Reparar antes de instalar APK. Nao declarar gate verde com base em testes anteriores.
2. HOME: autonomia do Raise desaparece ao parar mesmo havendo potencialmente ultima leitura retida. Causa local verificavel: HeroMetrics.value(id, BoardModel...) retorna numero somente com Reading.State.LIVE, apesar de BoardModel/RaiseTrip armazenarem STALE/RESTORED e respectiva idade. Corrigir exibicao contextual para RANGE somente quando ha numero e evidencia de origem; nunca rotular retido como ao vivo.
3. ECO: nos cenarios R2-05..07 (paginas 4..6) o card permanece SEM HISTORICO, porque EcoWeekly.evaluate(cur,ref,simulated) retorna SEM_HISTORICO para toda simulacao; as paginas 19..21 forcam o estado visual e nao validam o calculo. Implementar fixture coerente simulada X simulada no harness de teste sem permitir comparacoes real X simulado na producao.
4. Book: os 39 manifest records dizem OK, mas probe_counts e null em todos. O gerador tools/screen_book.py chama isso de 'sonda: ok' embora a sonda de geometria nao tenha sido executada. Gerar estado SONDAGEM_NAO_EXECUTADA e falhar o gate; executar VisualProbe em todos os cenarios. As paginas 1/2 (noite/dia) tem SHA de imagem identico; deve ser explicitamente avaliado e nao aprovado cegamente.
5. Som: a NWD nativa eh o caminho efetivo para radio/Bluetooth; o 308 Audio Studio eh DSP proprio para fontes controladas. Tornar 'Som da central (NWD)' a opcao principal; manter Audio Studio sob 'Avancado', com indicacao de fonte realmente processada. Nao aplicar equalizacao duplicada, nem prometer 31/32 bandas nativas por Binder sem contrato comprovado.

## 2. Receitas por arquivo - P0 autonomia

Arquivos exatos:
- android/app/src/main/java/br/os308/shell/vehicle/HeroMetrics.java
- android/app/src/main/java/br/os308/shell/vehicle/BoardModel.java
- android/app/src/main/java/br/os308/shell/vehicle/RaiseTrip.java
- android/app/src/main/java/br/os308/shell/vehicle/NwdTripStore.java
- android/app/src/main/java/br/os308/shell/vehicle/HeroProvenance.java
- android/app/src/main/java/br/os308/shell/screens/HomeScreen.java
- android/app/src/test/java/br/os308/shell/HeroMetricsMixTest.java e testes adicionais

Passos:
A1. Instrumentar transicoes para autonomia, registrando evento/sessao, origem, estado, idade, quadro Raise, valor bruto, motivo de descartes, sem VIN/identificadores pessoais.
A2. Confirmar caminho: NwdTripStore.TTL_MS=60.000 ms; RaiseTrip.HOLD_FD_MS=24 h; RaiseTrip.compute por monotonic; BoardModel.promoteRaise permite STALE se nao ha LIVE substituto; HeroMetrics.value apenas renderiza LIVE. Essa e uma causa concreta de sumico visual, mas testar se o quadro recebido muda para sentinela/zero durante marcha lenta tambem.
A3. Criar apresentador puro da autonomia com campos numero, unidade, origem, freshness, ageMs e explicacao. LIVE => '115 km - Carro ao vivo'; STALE/RESTORED Raise FD valido => '115 km - Ultima leitura do carro ha 8 min'; MISSING => 'Sem leitura'. Nao mostrar como LIVE.
A4. Considerar BoardModel.rangeBest somente depois de garantir que nao mistura original, estimativa e fontes simuladas. A estimativa so existe com nivel valido. Evitar fallback falseando valor.
A5. Caso o ultimo quadro FD 0x33 seja invalidado por sentinela, separar ultima autonomia fisicamente valida do ultimo quadro recebido. Nao estender retenção sem limite; invalide por abastecimento conhecido, reset Trip, troca de perfil/sessao, tempo excessivo, dados contrarios ou relogio alterado. Uma leitura velha deve expor a idade.
A6. Testes: ao vivo; 61 segundos sem novo 0x33; 10min; mais de 24h; parada com RPM ~800; quadro sentinela; reinicio/restaurado; dado simulado; CAN/OBD coexistindo; autonomia OEM contra estimada; sem nivel, nao inventar autonomia.

## 3. Receitas por arquivo - P0 ECO e folha animada

Arquivos:
- android/app/src/main/java/br/os308/shell/vehicle/EcoWeekly.java
- android/app/src/main/java/br/os308/shell/vehicle/DailyEconomy.java
- android/app/src/main/java/br/os308/shell/widget/EcoPanelPresenter.java
- android/app/src/main/java/br/os308/shell/widget/EcoLeafView.java
- android/app/src/main/java/br/os308/shell/screens/HomeScreen.java
- android/app/src/androidTest/java/br/os308/shell/visual/R2Fixture.java
- android/app/src/androidTest/java/br/os308/shell/visual/Visual25Instrumentation.java

E1. Separar tipo de dados (REAL, SIMULADO) do contexto de avaliacao (PRODUCAO/TESTE). Producao NUNCA compara simulado com historico real; harness pode injetar semana simulada e viagem atual simulada coerentes e avaliar resultados autenticos. Nao forcar estado do apresentador para aprovar regra de negocio.
E2. Conferir DailyEconomy.WeekRef: periodo 7 dias completos anteriores, minimo 3 dias OU 30km, Σkm/ΣL; registrar filtros usados e por que cada viagem nao entrou. A Home usa a mesma referencia que a tela diaria, embora a tela possa mostrar barras nao elegiveis para a referencia. Diferenciar claramente 'historia na tela' de 'historico comparavel'.
E3. Se trip tem dados mas referencia nao: texto 'Faltam X dias ou Y km validos'; se referencia existe e trip insuficiente: 'Mais X km para avaliar'; se parada com motor ligado: 'Consumo parado: X L/h' sem alterar ECO para falso consumo ruim. Dados estimados/calibrados/flex devem respeitar comparabilidade; sem dados suficientes estado neutro honesto.
E4. Implementar nova folha em Canvas/Path normalizada, sem bitmap redimensionado; largura de traco coerente, curvas suaves, nervura discreta, a11y via contentDescription. Estados: ECO+, NORMAL, ALTO_CONSUMO, SEM_REF, AGUARDANDO. ValueAnimator somente em transicao (250-350ms, alpha/scale/fill), com desligamento para reduzida animacao e modo conduite/baixo FPS. Evitar blur permanente/GPU pesada.
E5. Os cenarios R2-05,06,07 devem realmente exibir tres estados pela regra; R2-20,21,22 podem continuar como PREVIEW manual, mas nao contam no gate funcional. Incluir transicoes de histerese, parada longa, falta de dados e comparacao apos abastecimento com nova mistura.

## 4. Receitas de visual e book

- Home (pag 1..9, 19..23): o carro decorativo ocupa espaco relevante, o card ECO estreito torna a folha e textos confusos, 'desde a partida' e CTA competem, serviços quando AA indisponivel mantem area vazia. Priorizar velocidade e viagem; status secundario compacto; ECO com 1 linha de titulo + numero/status + 1 linha de explicacao; reduzir microlegendas; serviços flexiveis que colapsam quando inativos.
- Livro paginas 1 e 2: capturas exatamente iguais no manifest. Se a escolha for proposital (dark persistente), mudar nome do caso/teste; caso contrario consertar tema e diferenciar.
- Grafico diario (p.10/11/17/18): 2 fileiras de controles, linha de referencia parece dominar, rodape muito pequeno; simplificar chips, ampliar tipografia de eixos, etiquetar dias sem dado separado de 0 consumo.
- Carro/Painel (p.23): grande regiao escura vazia por dados simulados ausentes; balancear velocimetro e detalhes; nao encher com dados falsos.
- Status comandos (p.16): excesso de texto microscopico e desatualizado sobre ROM 0.6; modo tecnico paginado/scroll sinalizado.
- Ajustes (p.15): metade direita vazia; layout em coluna unica com menu compacto/duas colunas quando houver dados; nao preencher com decoracao.
- Manutencao (p.31): teclado cobre formulario; aplicar adjustResize + scrollTo focused field, garantir acao de salvar e CTA acima do teclado e restaurar estado apos IME.
- Viagens graficos (p.36): 2x2 graficos muito pequenos; ampliar selecao de grafico principal com opcao 'outros' em vez de 4 ilegíveis, labels e eixos legiveis.
- Viagens lista (p.37): linha inferior sob bottom nav; usar RecyclerView com bottom inset e scrollHint quando aplicavel.
- Tela Som (p.29): usa textos de fontes, nao centraliza ajuste nativo e muito espaco vazio; nova hierarquia 'Som da central' (primario) + 'Meu perfil de referência' + 'DSP avancado - somente para fontes cobertas'.

Regras de teste:
- 1024x600 mdpi e tambem 1024x600 com escala de fonte maior; dia/noite, carro parado/andando, AA ocupando area toda, dados estale, teclado IME, texto longo; screenshot real e screenshots AVD.
- Corrigir tools/screen_book.py: probe_counts=None => 'sonda: NAO EXECUTADA', nunca 'ok'; numero de testes de geometria preenchidos; screenshots noite/dia sao comparados por hash e semanticamente; casos nomeados com o estado exibido.
- Criar gates sem corte/overlap da top bar e bottom nav. Campos tecnicos longos podem rolar em telas dedicadas; telas de conducao nao exigem arraste.

## 5. Som - prioridade nativa e perfil do usuario

Arquivos:
- android/app/src/main/java/br/os308/shell/screens/EqScreen.java
- android/app/src/main/java/br/os308/shell/audio/AudioEngine.java
- android/app/src/main/java/br/os308/shell/audio/AudioPolicy.java
- android/app/src/main/java/br/os308/shell/media/NwdEqBaseline.java
- android/app/src/main/java/br/os308/shell/media/NwdEqReference.java
- android/app/src/main/java/br/os308/shell/media/NwdMediaGuard.java
- android/app/src/main/java/br/os308/shell/audio/DspSettings.java

Fatos do codigo: EqScreen tem botao 'Som da central' que chama Apps.NWD_AUDIO. NwdEqBaseline salva mcu_eq, treble, tenor, bass, heavy, fader, balance, loudness. NwdMediaGuard autoriza tx6 tipado com guarda arm_ctrl_ic=1 e guarda tambem tx31 bandas 11..20 sob condicoes. Isso NAO comprova acesso completo ao equalizador nativo com 32 sliders. O 308 Audio DSP tem EQ proprio (grafico 10 bandas e parametrico) para player proprio e AA; FM e Bluetooth nativos podem passar fora dele.

Pedido do proprietario: fazer do ajuste **nativo da NWD** a configuracao padrao/primaria para o conjunto Audiophonic Club KC 650 + JBL 5 polegadas + Taramps TS400x4, sem subwoofer.

S1. Tornar 'Som da central' botao principal; 'Ajustes avancados 308 OS' submenu secundario com aviso de fonte elegivel, sem prometer efeito no FM/BT.
S2. Criar perfil documentado 'Peugeot 308 Active 2015 - Audiophonic/JBL/Taramps (referencia)' com exatamente 31 frequencias fornecidas (ver CSV/JSON). Nao converter magicamente 31 pontos em EQ 32 bandas; identificar bandas reais e mapear somente quando a API for confirmada.
S3. Preservar estado atual NWD (backup NwdEqReference) antes de qualquer ajuste. Se usuario ja ajustou nativo com sucesso, oferecer 'Manter ajuste atual' como padrao, sem resetar. Exibir 'Ativo na central' somente apos readback confirmado; caso contrario 'Perfil de referencia, configurar no app NWD'.
S4. Nenhum comando I2C direto, ganho AMP via app, nem Global Equalizer por padrao. Nao ligar dupla EQ para FM/BT/AA. Aplicacao automatica da curva de 31 bandas somente apos identificar contrato do app nativo, ligar cada banda a mesma frequencia e validar em campo com undo.
S5. Loudness OFF, BassBoost OFF, Virtual Bass OFF, Surround OFF, balance 0, fader levemente dianteiro (+1) como preferencia recomendada; nao comandar sem confirmar suporte/codificacao native. Ganho do Taramps e HPF sao hardware, nao ajustes que o Android possa garantir. Manual Taramps 2 ohms indica HPF fixo 90Hz 12dB/oitava, confirmar versao exata.
S6. Testar audivelmente AA, radio NWD, Bluetooth e player local com volume igualado; A/B nativo vs DSP, clipping, retornos de fonte e preservacao apos ACC/reinicio. Evitar distorcao e risco a falantes.

## 6. Contrato de entrega para Claude Code

Arquiteto/gestor/integrador: Claude Opus. Executores: agentes Sonnet para codigo/testes mais delicados; Haiku para inventario e auditoria; no maximo 2 agentes simultaneos, proprietarios de arquivos distintos, consumo de tokens controlado.

Sprints sequenciais:
- A (Sonnet, M): autonomia RANGE e provas de retencao.
- B (Sonnet, M): ECO, fixture 100% simulada, folha animada, asserts de negocio.
- C (Sonnet, H): Home/Viagens/IME/layout 1024x600; casos principais no AVD e capturas.
- D (Sonnet, M): Som nativo como padrao de UX; perfil de referencia + descoberta de capacidades; sem TX 32 bandas incerto.
- E (Haiku, L): auditoria book/probes e tabelas de regressao; nao tocar classes que outros agentes estao editando.
- Principal (Opus, H): resolver integracao/merge, verificar CI, revisar diffs/QA, release; nao executar instalacao ou flash sem autorizacao especifica.

Gates obrigatorios:
1. CI verde em HEAD efetivo (Android Lint, Python e PowerShell; nao reutilizar CI anterior).
2. EPC/Range testes passando: sem valor falso, mostra ultima leitura retida com idade apropriada.
3. ECO funcional de ponta a ponta com fixture simulada consistente e caso real independente; estados numericos nas paginas de teste 4/5/6.
4. Nova folha comparada em varios tamanhos, sem distorcao e sem sobrecarga GPU; animacao so em mudanca de estado.
5. Book com sondagem nao nula, auditoria de hashes dia/noite, 1024x600 sem corte das telas primarias; IME sem ocultar campo.
6. Som NWD principal, com perfil de referencia somente; sem EQ duplo e sem gravacao irreversivel.
7. APK de teste vc42 ou proximo versionCode valido, hashes + instrucoes de instalacao e rollback. Base ROM0.8 continua; nova ROM so se for demonstrada necessidade e usuario autorizar.

## 7. Evidencias/estado de verdade

Book de telas: BOOK_book_vc41.pdf, 39 paginas, commit 485aa6c, AVD API25, 1024x600.
Manifest: 39 x status OK, 39 x probe_counts null; pagina1/2 com SHA PNG identico.
GitHub HEAD: cb8b18e; CI: https://github.com/brunosousa6/308OS/actions/runs/48787024315.
Proxima versao deve trazer relato de software, dados e integracao reais, sem transformar em 'CAMPO' evidencias do AVD.
