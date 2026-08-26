package br.com.ceramicacaramelo.backend.facade;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import java.util.List;

public interface IFacade {
    public String salvar(EntidadeDominio entidade);
    public String alterar(EntidadeDominio entidade);
    public String deletar(EntidadeDominio entidade);
    public List<EntidadeDominio> consultar(EntidadeDominio entidade);
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size);
}
