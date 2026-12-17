# Como trabalhar nesta esteira

1. Rode `VALIDAR_PACOTE.py --repo .`. Caminho ausente significa que o repositório mudou: ajuste o card antes de executar.
2. Uma onda por vez. Dentro dela, no máximo 2 cards em paralelo, e só se não dividirem arquivo (a coluna `arquivos` do backlog mostra).
3. O agente principal entrega o card ao executor, revisa o diff, roda testes e lint, e só então faz o commit. O executor não faz commit.
4. O código de `CODIGO_REFERENCIA` já passou em teste. Copie; não reescreva. Defeito achado nele: teste que falha primeiro, depois a correção.
5. Ao fechar o card: marcar `estado` no backlog, com o hash do commit. Estados: `A_FAZER`, `FEITO_TESTE`, `FEITO_CAMPO`, `BLOQUEADO`, `DESCARTADO`.
6. `FEITO_CAMPO` e a matriz de campo só mudam com resposta do Bruno.

## O que não fazer

- Refazer o que existe: Caixa-preta, Conexões, matemática de calibração, navegação tipada, notificações e cartão do Android Auto já estão prontos.
- Procurar a mensagem do WhatsApp dentro do protocolo do Android Auto. Ela não passa por lá (`04_PESQUISA_E_DECISOES.md`).
- Trocar o `gocsdk` ou outro binário de sistema. A 1.1 não muda nenhum.
- Ligar por padrão qualquer função nova antes do teste de campo dela.

## Pare e pergunte ao Bruno quando

- o card pedir permissão Android nova além de INTERNET;
- a solução exigir gravar a ROM antes da onda 7;
- uma função só funcionar mostrando texto com o carro andando;
- aparecer falha de Bluetooth que reinicia a central.
