---
name: 308os-token-efficiency
description: Regras e ferramentas de economia de contexto no 308 OS (RTK, Graphify, leitura parcial). Use antes de rodar comandos com saída grande ou navegar muitos arquivos.
---

# Economia de tokens — 308 OS

Medições reais em docs/AI_EFFICIENCY.md. Regras:
- **Testes:** `rtk test <cmd>` (−93% de bytes, preserva falhas). `rtk git status` (−89%).
- **NÃO usar** `rtk json` para dados que precisam de valores (é lossy) nem `rtk git log --stat` (sem ganho).
- **Navegação:** `graphify query "<pergunta>" --budget 800` e `graphify affected "<símbolo>"`; confirmar no código antes de decidir.
  Atualizar incrementalmente: `graphify update . --no-cluster` (local, sem LLM). Nunca rodar `graphify label` (envia ao LLM).
- Ler trechos (`Read offset/limit`, `grep -n`), nunca logs/dumps/APKs descompilados inteiros.
- Resultados extensos → arquivo + síntese de 150–300 palavras.
- Nunca resumir de forma destrutiva: endereços, tamanhos, checksums, erros críticos, evidências de compatibilidade, recuperação e segurança.
