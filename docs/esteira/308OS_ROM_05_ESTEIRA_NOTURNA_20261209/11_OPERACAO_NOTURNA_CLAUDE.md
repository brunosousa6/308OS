# 11 — Colocar Claude Code para executar a esteira no PC

A execução ocorre **na máquina Windows onde o Claude Code está instalado e onde vivem backups/chaves**. Este pacote NÃO inicia sessões no computador do usuário a partir do ChatGPT; o usuário deve abrir uma sessão local. Claude só trabalha enquanto a sessão e os recursos estiverem disponíveis.

## Preferência: sessão interativa longa

1. No PowerShell 7, a partir da raiz `C:\308OS`, executar o helper `scripts/iniciar_claude_noite.ps1` deste pacote (ele verifica existência, copia o prompt para o clipboard e chama o executável Claude interativo). Ou abrir `claude` manualmente na raiz do projeto e colar o conteúdo de `00_PROMPT_CLAUDE_EXECUCAO.md`.
2. Na sessão, usar **Auto** quando disponível e adequado para o trabalho offline (documentação oficial do Claude Code indica que Auto decide aprovar ações comuns e bloqueia as arriscadas). Alternativa: **Accept edits**, sabendo que comandos adicionais podem exigir aprovação manual. Não usar **Bypass permissions**/`dangerously-skip-permissions`; é incompatível com o projeto que tem firmware e ferramentas potencialmente destrutivas.
3. O prompt deve iniciar pelo inventário e continuar por N00..N17, salvando progressos e sem perguntar aprovações operacionais locais rotineiras. **Se uma permissão realmente exigir intervenção, respeitar o bloqueio**, salvar `NEXT_TASK.md` e continuar em outra frente sem contorná-la.
4. Não manter conexão ADB com a central durante a noite. Se houver serial antigo no ambiente, não usá-lo. Não colocar o pendrive na central para flash. A etapa noturna é de desenvolvimento, build, verificação e staging de arquivos.
5. Deixar o PC alimentado e configurado para não suspender involuntariamente durante a sessão, **sem modificar regras globais de energia por script**. Arquivos grandes podem exigir espaço de disco; o Claude deve interromper escrita se faltar espaço e não apagar o backup.
6. Ao retornar, ler primeiro `ENTREGA_ROM_05/RESUMO_EXECUTIVO.md` e os gates. Não interpretar a presença do ZIP como autorização de instalação.

## Retomar após fechamento da sessão

O Claude Code documenta `claude --continue` e `claude --resume` para retomar sessões. Na raiz do mesmo repositório, retomar a sessão e pedir: “Leia `SESSION_HANDOFF.md`, `ENTREGA_ROM_05/NEXT_TASK.md` e os gates. Continue a esteira a partir do próximo marco seguro, sem repetir o que já passou.”

**Referências oficiais**: <https://code.claude.com/docs/en/how-claude-code-works> (sessões e permissões); <https://code.claude.com/docs/en/troubleshooting> (falhas, travas e retomada).

## Quando não usar execução desassistida

Se o Claude precisar instalar dependência nova, ativar serviço externo, elevar privilégio, entrar no recovery, gravar imagem, alterar settings de produção ou fazer uma operação não prevista, manter a tarefa bloqueada e seguir com o backlog seguro. Não criar um runner com permissões irrestritas para “trabalhar a noite toda”.

## Limites para uso de modelos

A instrução de esforço baixo/médio/alto é **meta de roteamento**. A disponibilidade desses controles depende do plano/modelo/versão do Claude Code. Quando não houver escolha de esforço, escolher Haiku/Sonnet/Opus segundo a criticidade sem mentir sobre parâmetro inexistente. O Claude principal continua sendo arquiteto e executor; subagentes são opcionais.
