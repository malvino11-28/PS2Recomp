# ANGRecompAndroid

- Este repositório é o port Android independente de Drakengard.
- Trabalhe somente nesta cópia local e nos repositórios pertencentes a `malvino11-28`.
- Nunca faça push, commit ou alterações em `Berry-Wilson/Drakengard-PC` ou `Berry-Wilson/PS2Recomp`.
- `external/PS2Recomp` deve usar o fork `malvino11-28/PS2Recomp`.
- Preserve o funcionamento existente do port para Windows.
- Não adicione ISOs, arquivos extraídos do jogo, saves, APKs, bibliotecas `.so`, objetos, caches ou pastas de build ao Git.
- Mantenha as adaptações específicas de Android em arquivos rastreáveis e explique como reproduzir a compilação.
- Antes de editar, confira o estado Git do repositório pai e do submódulo.
- Antes de cada commit ou push, mostre os arquivos e diffs envolvidos. Não faça commit nem push sem meu pedido explícito.

## Commits, pushes e releases

- O Codex pode criar commits e fazer push de alterações relacionadas ao port somente nos repositórios da conta `malvino11-28`.
- O Codex não pode enviar alterações aos repositórios originais dos autores.
- Para correções e funcionalidades pequenas, o Codex pode criar tags e publicar GitHub Releases `v0.x.x` sem pedir autorização prévia, desde que:
    - a build correspondente tenha sido concluída com sucesso;
    - as notas descrevam o que mudou;
    - o resumo da release deixe claro o que foi testado e o que ainda está pendente, incluindo testes no Galaxy A54;
    - nenhum arquivo do jogo, BIOS, chave ou outro dado protegido seja incluído.
- Para versões grandes, mudanças de escopo, versões estáveis ou versões `v1.0.0` em diante, o Codex deve preparar a proposta e aguardar minha autorização explícita antes de criar a tag ou publicar.
- Após publicar qualquer versão, o resumo final deve informar a tag, o link da release, as mudanças, o resultado da build e os testes realizados ou pendentes.