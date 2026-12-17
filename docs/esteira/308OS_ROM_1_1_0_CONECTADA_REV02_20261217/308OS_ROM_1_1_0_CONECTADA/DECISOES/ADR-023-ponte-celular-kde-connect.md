# ADR-023 · Ponte com o celular pelo protocolo do KDE Connect

Estado: **proposta** (D1) · 2026-12-17

**Contexto.** O cartão do WhatsApp precisa de remetente, texto e resposta. O Android Auto não entrega nada disso à central: só a imagem da tela. A central já entra no hotspot do celular.

**Decisão.** Celular com o app KDE Connect, sem modificação. A central tem um cliente próprio e mínimo, em Java, sem biblioteca e sem copiar código do projeto. Usa só identidade, pareamento, notificação, resposta, bateria e "fazer tocar".

- Descoberta por IP direto (gateway do Wi-Fi). A descoberta por broadcast falha em hotspot, segundo relatos do projeto.
- TLS 1.2 com certificado fixado no pareamento. Certificado diferente: conexão recusada, sem novo pareamento automático.
- Versão do protocolo abaixo da 8 recusada, para impedir rebaixamento.
- Só os pacotes `com.whatsapp` e `com.whatsapp.w4b`.

**Consequências.**
- O app passa a ter a permissão INTERNET, hoje ausente e pendente de decisão no projeto.
- O KDE Connect precisa de acesso às notificações e de ficar ativo no celular.
- Sem hotspot não há cartão. Android Auto e Bluetooth seguem iguais.
- Só chega o que o WhatsApp põe na notificação: conversa silenciada ou aberta na tela pode não aparecer.

**Alternativas descartadas.** Canal de notificação do Android Auto (não entrega o conteúdo). Mensagens por Bluetooth MAP (não cobre o WhatsApp). WhatsApp Web na central (sessão completa no carro, pesado). App próprio no celular: fica como plano B se F05 falhar.

**Rever quando** o KDE Connect mudar de protocolo ou F05/F06 reprovarem.
