# Referencia de roteamento: disponibilidade primeiro, economia sempre

O Codex CLI pode ter um conjunto diferente do catalogo da API, segundo conta, plano e versao. O Claude deve ler `codex exec --help` e verificar modelos na instalacao real, **nao inventar disponibilidade**. Se `gpt-6-luna` nao aceitar, usar o menor modelo autorizado da conta; se `gpt-6.2-sol` indisponivel, usar alternativa equivalente e registrar fallback. Os nomes abaixo sao sugestoes, nao reserva de capacidade.

- `gpt-6-luna`: small bounded edits, QA, docs, tests: `model_reasoning_effort=low`.
- `gpt-6.2-sol`: feature Java/Kotlin integrativa: `low`, `medium` para AIDL e ROM.
- `gpt-6.3-astra`: sem uso por padrao; somente se o Claude provar necessidade tecnica. Nao trocar automaticamente para maior.

Fonte de orientacao tecnica: `https://developers.openai.com/api/docs/guides/model-selection` e `https://developers.openai.com/pt-BR/docs/sandboxing`. Sandbox CLI `workspace-write`, aprovacoes `on-request`, nunca full access automatizado. O Codex e ferramenta de execucao **no ambiente do usuario**, nao foi executado na criacao deste pacote.
