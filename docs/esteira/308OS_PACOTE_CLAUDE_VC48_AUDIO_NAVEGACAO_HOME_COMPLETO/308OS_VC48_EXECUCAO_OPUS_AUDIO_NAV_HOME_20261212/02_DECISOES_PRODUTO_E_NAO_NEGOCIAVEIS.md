# 02 — Decisões de produto fechadas pelo arquiteto

## Decisão D1 — o que é a próxima versão
**APK vc48** sobre ROM 0.8. Home V3 permanece (velocímetro+ECO | Peugeot central | AA+Minha viagem). **Não reescrever a Home nem criar outra ROM por mudança visual.** Acrescentar manobra acima do carro, persistência opcional de som, experiência Waze minimizada e QA.

## Decisão D2 — som deve ser verdadeiramente nativo
Os ajustes que o usuário prefere são os do `com.nwd.audioset`. O 308OS deve **capturar o estado do hardware suportado** e oferecer restauração verificável. A curva de 31 frequências anteriormente registrada é orientação acústica, **não pode virar tx31/32 bandas por aproximação não validada**. Não ligar DSP do 308OS em cascata automaticamente.

## Decisão D3 — auto-restauração depende de confirmação explícita
- Padrão de fábrica **OFF**.
- Usuário CAPTUROU perfil em Som > Meu som.
- Usuário APLICOU manualmente e ouviu o resultado, selecionou **Confirmei no som**.
- Só então permitir botão `Restaurar meu som ao ligar`.
- O toggle OFF deve ser simples e funcionar mesmo se ocorrer falha anterior.
- Não alterar EQ durante ré, chamada ou estado NWD desconhecido.
- Uma tentativa lógica por ciclo de boot, com espera limitada e logs curtos. Sem loop eterno.
- NÃO alterar volume principal e não fazer fade de volume arriscado por comando não autorizado.

## Decisão D4 — navegação visual depende de evento real
- A seta só aparece quando existe **manobra com origem explícita e recente**, ou um simples indicador neutro de navegação ativa quando apenas o status é conhecido.
- Direção, distância, rua e ETA são dados de navegação, não adivinhação pelo GPS/volante/sinalização.
- Animação somente na atualização de manobra ou limiar de distância, sem piscar continuamente.
- Rotas encerradas, vencidas, AA desconectado e ré escondem a orientação. Nunca congelar seta velha fingindo estar viva.

## Decisão D5 — Waze com alertas de radar
Prioridade real:
1. Manter **áudio de navegação do Android Auto** audível quando o AA está minimizado (incluindo avisos que o Waze produzir).
2. Permitir acesso rápido ao Waze pela tela de Navegação e voltar à Home, sem forçar “start Waze no telefone” usando protocolo não documentado.
3. Mostrar instrução de manobra na Home via AA.
4. Alertas visuais de radar SOMENTE quando uma fonte concreta entregar evento explícito testado. Caso contrário a UI indica **`Alertas do Waze: via áudio do aplicativo`** sem inventar alerta visual.

## Decisão D6 — UX em 1024x600 e segurança
- Stage central não encolhe quando a seta aparece: overlay ocupa região livre acima do carro e mantém dimensões constantes.
- Não sobrepor imagem do Peugeot, faróis, abertura nem a barra de status. Não colocar alertas perto dos botões críticos.
- Simulado identificado claramente; não gravar dados sintéticos no MyTrip real.
- Estrutura da tela dividida 75/25 vc47 e correção `SurfaceView.gatherTransparentRegion()` são **regressões proibidas**.
- Com câmera de ré ou chamada ativa, conservar priorização atual de áudio/vídeo sobre a UI.

## Decisão D7 — nível de entrega
- Código e testes **mais** APK gerado, instalado no AVD com GUI e usuário pode clicar.
- Nunca contabilizar como sucesso físico: `Settings.System` mudou; `tx6` aceito; emulador passou; Waze sem teste no telefone.
- Uma alteração da HAL/driver exige especificação, simulação/bancada e autorização separada. Não fazer flash agora.

## Decisão D8 — uso de agentes e orçamento
- Claude Code Opus: arquiteto/integrador/revisor dos contratos.
- Agentes Sonnet: código; Haiku: testes estáticos, inventário, documentação, relatórios e repetição mecânica.
- Até dois agentes simultâneos. Sem Codex. Não transferir decisões de arquitetura para agente barato.
- Habilidades RTK, Caveman, Graphify, Superpowers: detectar se instaladas e usar quando aplicáveis; registrar ausência, sem travar por inexistência.
