# Agente D — Waze e navegação minimizada sem promessas falsas

**Modelo:** Claude Sonnet · **Esforço:** médio · **Branch/worktree:** `feat/vc48-navigation-waze-integration`.

## Objetivo
Provar o que o 308OS pode fazer sobre Waze/Android Auto **com as APIs reais** e implementar atalhos/configuração coerentes.

## Arquivos sob posse

- `android/app/src/main/java/br/os308/shell/screens/NavScreen.java`
- `android/app/src/main/java/br/os308/shell/core/Apps.java`
- `android/app/src/main/java/br/os308/shell/core/Prefs.java` (somente chave de preferência se aprovada pelo Opus)
- `docs/research/WAZE_AA_NAVIGATION_CONTRACT_VC48.md` (novo)
- testes do atalho de navegação/intent, sem tocar AIDL.

## Receita

1. Confirmar que `Prefs.aaMode() = MINIMIZED` já é padrão de sessão AA, preservando áudio/navegação, sem Surface.
2. Deixar a tela Navegação oferecer atalho claro para `Android Auto minimizado` e `Dividir agora` quando sessão viva; usar `AaModeController` existente.
3. Se Waze está instalado na **central**, manter atalho `Apps.WAZE` que abre localmente com intent segura. **Não afirmar que abrirá Waze instalado no celular**.
4. Para Waze no telefone, orientar que usuário escolha Waze no Android Auto e configure alertas sonoros no próprio telefone. Não falsificar inicialização remota de pacote.
5. Testar no carro: Waze ativo + AA minimizado → orientação chega e alerta sonoro é ouvido? Repetir com Google Maps para ver diferença de fontes.
6. Investigar `AapNavigation`/proto para evento de speed camera/limite. Registrar assinatura/arquivo e prova; se ausente, marcar recurso gráfico `NÃO SUPORTADO`, sem fallback inventado.
7. Não utilizar `NotificationService` da central como fonte de notificação do telefone. Ele só tem permissões locais e não recebe Waze remoto.
8. Reportar: `AA turn-by-turn comprovado` vs `radar gráfico indisponível` vs `alerta audível observado em campo`.

## Não fazer

- scraping de Waze via AccessibilityService/overlay;
- leitura de tela ou áudio do telefone sem consentimento;
- alertas de radar por estimativa de velocidade atual;
- coleta de locais completos no log;
- instalar novo Waze na central sem pedido.
