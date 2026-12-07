# Validação visual e funcional — V3

**Responsáveis:** Q1/V3-12 (ferramentas), Q2/V3-13 (instrumentação/fixtures Android), H1 (execução) e R (revisão independente). O aceite verifica os riscos alterados; não se mede qualidade pela quantidade de testes.

## 1. Camadas de evidência

| Camada | O que comprova | O que não comprova |
|---|---|---|
| Leitura do código/diff | Ramo, contrato, dependência e risco demonstrável | Execução correta no dispositivo |
| Teste puro JVM/Python/PowerShell | Regra e sequência controladas; casos de falha reproduzíveis | USB, Bluetooth, áudio físico, driver NWD |
| Instrumentação Android API25 | Views, SQLite/API e comportamento do Android naquela imagem | Hardware/ROM NWD e som do carro |
| Captura de fixture Android | Layout, texto, estado, bounds e alvo naquela configuração | Fonte física do dado ou vídeo AA real |
| Campo | Efeito observado na central identificada, dentro da janela anotada | Todos os cenários não exercitados |

Toda captura de laboratório mantém **SIMULADO**. Screenshot do mock HTML, de API36 ou de uma versão antiga pode ser referência complementar, mas não substitui a evidência de UI Java/API25 do candidato.

## 2. Preparar o laboratório sem confundir alvos

1. Identificar o AVD registrado `os308_t3_71`; confirmar API25, orientação horizontal, 1024×600 e160dpi. Registrar valores observados, incluindo área útil após barras. Não presumir600dp livres para a coluna AA.
2. O helper aceita somente serial explícito de emulador (`emulator-...`) e confirma a propriedade de emulador antes de qualquer comando mutável. Dispositivo por IP ou USB físico é recusado. Não escolher o primeiro dispositivo conectado automaticamente.
3. Usar pacote de ensaio `.eval` e dados sintéticos identificados. Se for necessário `-Pemu`, registrar que o APK exclui as bibliotecas ARM; ele nunca é candidato de instalação na central.
4. A base possui `br.os308.shell.vehicle.A4Instrumentation` configurado como runner de armazenamento. Criar/selecionar runner de UI próprio de forma explícita, preservando o caminho do A4. Não acionar limpeza/semeadura de banco para uma captura visual por engano.
5. Fixtures ficam em código de teste, ou no mecanismo de simulação já autorizado e isolado. O launcher de produção não ganha receiver, segredo, endpoint ou flag oculta para injetar dados como reais. Não importar o banco do carro no laboratório por conveniência.
6. Não rodar dois agentes contra o mesmo AVD. Registrar dono do dispositivo, horário e liberação. Ensaios de banco e capturas de UI são sequenciais.

Q2 define os estados por interfaces de teste existentes ou uma extensão mínima de testabilidade. O objetivo é renderizar **as Views de produção**, não desenhar outra interface semelhante. O método de injeção e sua exclusão do APK de campo devem ser revisados.

## 3. Captura íntegra e reproduzível

O caminho obrigatório é a **rota de laboratório já documentada e revisada do projeto**, com transporte ADB controlado. A skill de diagnósticos exige `Adb308.psm1`; a definição de `toolkit-developer` também admite `toolkit/device.py`, mas nenhum deles permite hoje `screencap` pela lista de comandos. Não substituir uma recusa por `subprocess` chamando ADB diretamente nem acrescentar uma exceção genérica à guarda da central.

Há uma rota existente específica de emulador: `scripts/avd_rom_sim.ps1` declara separação da guarda da central, fixa `emulator-<porta>`, recusa identificadores da NWD e exige `ro.kernel.qemu=1`. `docs/TEST_PLAN.md` já documenta captura nesse laboratório. Use essa base somente depois de conferir o contrato atual. O script ainda não possui captura binária: seu `Invoke-Emu` transforma stdout em texto e **não serve para PNG**.

Q1 prepara o patch mínimo de uma operação fechada de captura, com argumentos controlados, validação do alvo e saída binária. O principal verifica a exceção de laboratório existente, revisa e integra o patch; a execução cabe ao principal/H1 dentro de seu escopo permitido. Q1 não ganha por este texto uma exceção implícita à definição de seu agente. A captura não usa `root`, `remount`, `Apply`, receitas de ROM ou alterações de sistema. Mantenha os comandos e guardas da central intactos, assim como Simulate/DryRun e testes relevantes. Se o contrato local tiver mudado e não permitir essa rota, registrar a condição concreta; não contorná-la.

Capture PNG lossless com bytes preservados, sem pipeline textual do Windows PowerShell legado. Confira assinatura PNG, dimensões e SHA-256. A capacidade binária de `Invoke-308StreamToFile` pode servir de referência de implementação, mas sua guarda continua aplicável: ela não autoriza `screencap` por si só.

O **OpenATX/uiautomator2 é opcional** e usa ADB internamente. Antes do piloto, Q1 verifica se seu transporte pode cumprir o contrato de laboratório com alvo explícito. Somente confirmar o serial não resolve a exigência do canal. Se não houver integração conforme e pequena, registrar **piloto não adotado** e continuar pela captura do laboratório; não instalar o auxiliar nem editar regras para fazê-lo passar.

No OpenATX 3.10.0, a captura padrão passa por JPEG qualidade80; salvar depois com extensão.png não recupera os pixels. Se usar a API da ferramenta, selecionar `screenshot(quality=None)` e salvar PNG. Fonte e procedimento estão no documento06.

Para cada caso, registrar:

- SHA completo do código e estado limpo/sujo; versão, versionCode, pacote, flavor, `-Pemu` e hash do APK realmente instalado.
- Serial do emulador, API/build da imagem, resolução, densidade, orientação e bounds úteis.
- Tema/dia-noite, escala do tema e escala Android **separadas**, perfil e identificação/hash dos assets relevantes.
- Cenário, fixture, fonte SIMULADA, modo AA, lado da coluna e bloqueio ativo.
- Caminho e hash de PNG, XML de hierarquia, resultado, revisor, limitações e achados.

Exemplo de esquema: `modelos/MANIFESTO_VISUAL.json`. Arquivos em `diagnostics/ui_v3/<sha>/` ou diretório local equivalente, respeitando `.gitignore`. Relatório versionado pode referenciar metadados e imagens sintéticas sem dados pessoais; marca e dados privados seguem a regra existente. Não publicar automaticamente todos os PNGs no Git.

Relógio, música, sinais e progresso da fixture devem ser estáveis o suficiente para comparação. Controle o relógio da fixture; não ajustar o relógio real do sistema para fazer a imagem passar. Máscaras de diferença só podem cobrir regiões dinâmicas previamente enumeradas; jamais mascarar média, qualidade, estado, controles ou erro de persistência.

## 4. Vinte cenários visuais, sem produto cartesiano desnecessário

A matriz executável está em [10_MATRIZ_VISUAL.csv](10_MATRIZ_VISUAL.csv). As primeiras oito capturas cobrem Home e AA dividido em dia/noite, Histórico de dia, **Minha viagem / Atual de noite em escala de tema 1,2**, e Ajustes em dia/noite. Os demais casos dessa primeira parte usam escala de tema 1,0. As doze capturas restantes concentram os riscos:

| Casos | Situação |
|---|---|
| UI-09 | Home, consumo parcial e retenção, fonte do tema 1,2 |
| UI-10/11 | AA dividido, Minha viagem parcial, fonte 1,2, normal/invertido |
| UI-12 | Histórico com legado, ausência e texto longo, fonte 1,2 |
| UI-13 | Categoria de Ajustes em fonte 1,2 |
| UI-14 | Som Bluetooth/FM sem DSP do app, fonte 1,2 |
| UI-15 | AA cheio, controles do Shell, fonte 1,2 |
| UI-16 | Home com bloqueio por chamada/ré e motivo legível |
| UI-17 | Histórico com erro de persistência visível |
| UI-18 | Computador original Trip A com dados antigos |
| UI-19 | Computador original Trip B com campos ausentes/incompletos |
| UI-20 | Home com tema/abas/atalhos personalizados preservados |

Trip B com campos incompletos **não** recebe automaticamente a classificação de cobertura de combustível de Minha viagem. São fontes e semânticas diferentes. Uma captura pode conter mais de um item histórico sintético para exercitar qualidades, mas não confundir esses dados com amostras de campo.

As escalas da matriz referem-se ao tema do app. Manter e registrar a escala Android observada, preferencialmente1,0 para isolar a variável. Se houver evidência de problema específico da escala do Android, acrescentar um caso dirigido; não alegar que testar uma escala prova a outra.

Capture a referência antiga sob condições equivalentes quando disponível. Para o resultado final, cada cenário deve apontar o código integrado atual. Se uma correção mudou um componente comum depois das capturas, refazer somente os casos afetados e atualizar seus hashes; não manter imagem velha com SHA novo.

## 5. Aceite visual objetivo

- Nenhuma sobreposição involuntária ou conteúdo essencial fora dos bounds.
- Números, unidades, condição parcial/ausente e motivo de bloqueio visíveis; sem `ellipsis` para informação crítica. Título longo de música pode truncar com detalhe acessível.
- Ações principais com área real de toque de pelo menos64 dp; buscar76 dp onde o espaço permitir. Ícone desenhado e área de toque não são a mesma medida.
- Controles FULL consomem seus eventos; toques fora deles seguem para AA. TouchDelegate, se usado, não invade o alvo vizinho. Fixture não comprova o toque real no vídeo projetado.
- Estado não depende somente da cor. Contraste calculado nos padrões é conferido com o fundo efetivo/alpha; cores personalizadas explícitas não são sobrescritas silenciosamente.
- Escala1,2 não é ignorada por `setTextSize` aplicado depois de `Ui.text`; o texto cresce e o layout se adapta, ou reduz informação secundária.
- Seleção de aba e retorno são coerentes; original Trip A/B e Minha viagem não se confundem.
- Falha de leitura/gravação não vira histórico vazio; preferências e perfil continuam preservados.

Q2 pode registrar bounds/ellipsis de TextViews e hit rectangles por instrumentação para ajudar a revisão. XML de hierarquia não prova sozinho que o texto foi desenhado completo; widgets Canvas/Surface precisam de inspeção visual e, quando aplicável, evidência de geometria. Uma captura vazia ou uma tela de carregamento não aprova o cenário.

Pixelmatch produz material para revisão, não uma aprovação estética automática. Mudanças intencionais de layout devem ser revisadas antes de atualizar referências. Não aumentar threshold ou trocar golden automaticamente para esconder diferença inesperada.

## 6. Regressões funcionais que justificam testes

| Conjunto | Casos essenciais | Responsável |
|---|---|---|
| Tempo | restore com mono/civil controlados; avanço aumenta idade sem mudar carimbo | C2a |
| Atualização | legado sem capacidade; backup nativo válido; escritor ativo; conjunto incompleto; corrupção/hash divergente; interrupção; timeout/cancelamento; retorno em cópia | C1 |
| CAN | cache contínuo 30 s, pós-rebind, silêncio, média/unidade isoladas, fora de ordem, geração, constante com aquisição comprovada, fallback/ausência | C2b |
| AA suspensão | callback atrasado entre sessões, razões nas duas ordens, uma termina, serviço/vínculo antigo, ACK/PCM, minimizar e PREPARE distintos | C3a |
| EQ | referência vazia/parcial, persistência falha, zero envios, recuperação/readback, reprodução/DSP independentes | C3b |
| Tema/rotas | padrão novo sem JSON; JSON salvo preservado; `history` aceito; atalhos antigos; novas rotas de edição herdam gates | U0 |
| Viagem na UI | estimado+completo; estimado+parcial; medido+parcial; misto; legado; média ausente; retenção e erro persistente | U1 |
| AA modos | três preferências × manual/automático; Agora não altera Ao conectar; minimizar não desconecta; inverter preserva sessão; bloqueio mantém modo real | U2 |
| Configuração/som | valor salvo mantém semântica/perfil; fonte sem DSP não mostra efeito aplicado; estado desconhecido não vira som original garantido | U3 |

Reaproveitar testes existentes e acrescentar só contraprovas relevantes. Não escrever testes unitários que apenas repetem um rótulo, margem ou cor. Não suprimir teste, ampliar tolerância sem motivo ou usar repetição até verde como solução.

## 7. Gates finais e comandos de referência

Executar com JDK17 e SDK existentes, versão local confirmada. Os comandos abaixo são os gates da CI consultada; adaptar sintaxe do shell sem alterar o escopo. Rodar no diretório indicado e preservar logs completos fora do retorno curto.

Na raiz:

```text
python -m unittest discover -s tests -v
pwsh -NoProfile -File tests/test_scripts.ps1
```

Em `android/`:

```text
./gradlew --no-daemon testEvalDebugUnitTest testLauncherDebugUnitTest :nwdsim:testCanDebugUnitTest :nwdsim:testBtDebugUnitTest :nwdsim:testSettingDebugUnitTest :nwdsim:testRadioDebugUnitTest :aaengine:testDebugUnitTest :audiodsp:testDebugUnitTest
./gradlew --no-daemon lintEvalDebug lintLauncherDebug :nwdsim:lintCanDebug :nwdsim:lintBtDebug :nwdsim:lintSettingDebug :nwdsim:lintRadioDebug :aaengine:lintDebug :audiodsp:lintDebug
./gradlew --no-daemon assembleEvalDebug assembleLauncherDebug
```

No Windows usar `gradlew.bat` quando apropriado; `JAVA_HOME` aponta ao JDK17 já instalado, sem mudança global. RTK pode resumir saída, mantendo os erros íntegros. Suíte completa em marco final, não a cada ajuste de texto. O runner visual e o ensaio SQLite têm comandos próprios, registrados depois que forem implementados; não inventar um `connectedAndroidTest` universal que execute o A4 por acidente.

O build de campo deve ser feito sem `-Pemu`; distinguir caminho/hash do APK usado para screenshots. Verificar ABI ARMv7, assinatura, seis assets de marca esperados e ausência de dispositivos/fixtures de teste não autorizados no launcher. Comparar com o candidato de referência documentado; não tratar o debug da CI como automaticamente equivalente ao APK local.

## 8. Revisão e fechamento

Antes do congelamento para capturas/revisão/gates, o principal grava a versão final em `android/version.properties`. R recebe SHA congelado, diff, matriz e manifestos. Verifica os riscos funcionais e abre as imagens; ler apenas o relatório do autor não basta. Registra importante/menor, cenário, evidência e ação. Gates finais só aprovam a versão e o SHA efetivamente ensaiados; mudança posterior de versão ou código exige regressão afetada e novo build/hash. V3-16 arquiva esse resultado, sem incrementar versão depois da validação. Commit posterior exclusivo de documentos fica separado do `code_sha` no manifesto.

Concluídos os testes necessários, parar expansão opcional e entregar. Sem central, manter pendentes: aquisição real CAN, OBD/GOC, som/AudioTrack, volante, menus do visor, USB/vídeo/toque AA e legibilidade física sob iluminação real.
