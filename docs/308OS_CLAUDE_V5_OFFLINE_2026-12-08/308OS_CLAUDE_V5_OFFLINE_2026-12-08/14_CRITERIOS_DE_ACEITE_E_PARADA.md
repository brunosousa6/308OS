# Critérios objetivos de aceite e regras de parada

## Gates mínimos por frente

| Frente | Requerido para CONCLUÍDO OFFLINE |
|---|---|
| A3/Eval | P0 proveniência + controle global protegidos; P1 layout/popup; testes; screenshots AVD 1024x600 dos pontos afetados; não regredir Launcher |
| A4/SIGSTOP | Revisão adversarial, correções com negativos, Linux/WSL (se disponível), AVD API25 com writer sintético, teste de retomada/processo e relatório de guarda; caso não seja possível, estado BLOQUEADO documentado |
| A5/diagnóstico | Causas comprovadas e testes sintéticos; pendências de campo claramente separadas; nenhuma alegação de que vc31 OBD/AA foi validada no carro |
| A0/gates | Python + PowerShell7 + JVM Android + lint + builds com contagens, falhas/skip e commit identificado; CI no novo HEAD verde após push |
| A6/revisão | zero críticos sem tratamento; importantes corrigidos ou justificadamente bloqueantes; provas e linhas específicas |
| A7/release | APKs locais ARM corretos, assinatura/ABI/marca/versão/hash/commit rastreáveis; sem anúncio de autorização para instalação |

## Regras de parar ou bloquear

- Tentativa de conexão à central física ou comando cuja serial não seja explicitamente emulador comprovado.
- SIGSTOP/CONT de processo real, raiz/ADB de campo, instalação, troca HOME, escrita CAN/MCU/ROM.
- Falha de teste que ameaça dados, esquema SQLite ou guardas: **fail-closed**, sem liberação por exceção manual.
- CI só verde em commit anterior: não anunciar HEAD final verde.
- QA depende de arquivos de `diagnostics/` inexistentes: marcar evidência ausente, não simular captura histórica.
- Flakiness repetida sem causa: registrar bloqueio, não mascarar por retries ilimitados.
- Conflito entre agentes nos mesmos arquivos: pausar escrita, integrar e redespachar corretamente.
- Budget curto: reduzir agentes/esforço e trabalhar P0/P1; não pular verificação de segurança.

## Resultado final ideal

1. Frontend Eval seguro e com proveniência por valor.
2. Análise V4-13 com status correto — aprovado EM LAB ou bloqueado, nunca "pronto no carro" apenas por PC.
3. Gates reproduzíveis e revisão independente.
4. Candidato em PC rastreável (se construído).
5. Próxima visita preparada documentalmente.
6. Nenhuma tentativa de acesso ao carro durante toda a sessão.
