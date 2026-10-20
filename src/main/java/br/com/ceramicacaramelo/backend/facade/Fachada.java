package br.com.ceramicacaramelo.backend.facade;

import br.com.ceramicacaramelo.backend.dao.ClienteDAO;
import br.com.ceramicacaramelo.backend.dao.IDAO;
import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.dto.PageDTO;
import br.com.ceramicacaramelo.backend.strategy.IStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class Fachada implements IFacade {

    private Map<String, IDAO> daos;
    private Map<String, Map<String, List<IStrategy>>> rns;

    @Autowired
    public Fachada(ClienteDAO clienteDAO,
                   br.com.ceramicacaramelo.backend.dao.PecaDAO pecaDAO,
                   br.com.ceramicacaramelo.backend.dao.PedidoDAO pedidoDAO,
                   br.com.ceramicacaramelo.backend.dao.CupomDAO cupomDAO,
                   br.com.ceramicacaramelo.backend.dao.UsuarioDAO usuarioDAO,
                   br.com.ceramicacaramelo.backend.dao.LogTransacaoDAO logTransacaoDAO,
                   jakarta.persistence.EntityManager entityManager) {
        daos = new HashMap<>();
        daos.put(Cliente.class.getName(), clienteDAO);
        daos.put(br.com.ceramicacaramelo.backend.domain.Peca.class.getName(), pecaDAO);
        daos.put(br.com.ceramicacaramelo.backend.domain.Pedido.class.getName(), pedidoDAO);
        daos.put(br.com.ceramicacaramelo.backend.domain.Cupom.class.getName(), cupomDAO);
        daos.put(br.com.ceramicacaramelo.backend.domain.Usuario.class.getName(), usuarioDAO);
        daos.put(br.com.ceramicacaramelo.backend.domain.LogTransacao.class.getName(), logTransacaoDAO);

        rns = new HashMap<>();

        // Regras de Negócio para Cliente
        List<IStrategy> rnsSalvarCliente = new ArrayList<>();
        rnsSalvarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarDadosObrigatoriosClienteStrategy());
        rnsSalvarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarCpfValidoStrategy());
        rnsSalvarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarTelefoneClienteStrategy());
        rnsSalvarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarCpfUnicoStrategy(entityManager));
        rnsSalvarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarEmailUnicoStrategy(entityManager));
        rnsSalvarCliente.add(new br.com.ceramicacaramelo.backend.strategy.GerarCodigoClienteStrategy());
        rnsSalvarCliente.add(new br.com.ceramicacaramelo.backend.strategy.CriptografarSenhaClienteStrategy());

        List<IStrategy> rnsAlterarCliente = new ArrayList<>();
        rnsAlterarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarExistenciaClienteStrategy(entityManager));
        rnsAlterarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarDadosObrigatoriosClienteStrategy());
        rnsAlterarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarCpfValidoStrategy());
        rnsAlterarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarTelefoneClienteStrategy());
        rnsAlterarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarCpfUnicoStrategy(entityManager));
        rnsAlterarCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarEmailUnicoStrategy(entityManager));
        rnsAlterarCliente.add(new br.com.ceramicacaramelo.backend.strategy.CriptografarSenhaClienteStrategy());

        List<IStrategy> rnsExcluirCliente = new ArrayList<>();
        rnsExcluirCliente.add(new br.com.ceramicacaramelo.backend.strategy.ValidarExistenciaClienteStrategy(entityManager));

        Map<String, List<IStrategy>> rnsCliente = new HashMap<>();
        rnsCliente.put("SALVAR", rnsSalvarCliente);
        rnsCliente.put("ALTERAR", rnsAlterarCliente);
        rnsCliente.put("EXCLUIR", rnsExcluirCliente);
        rnsCliente.put("CONSULTAR", new ArrayList<>());

        rns.put(Cliente.class.getName(), rnsCliente);

        // Regras de Negócio para Peças de Cerâmica
        List<IStrategy> rnsSalvarPeca = new ArrayList<>();
        rnsSalvarPeca.add(new br.com.ceramicacaramelo.backend.strategy.ValidarDadosObrigatoriosPecaStrategy(entityManager));
        rnsSalvarPeca.add(new br.com.ceramicacaramelo.backend.strategy.GerarSkuPecaStrategy());
        rnsSalvarPeca.add(new br.com.ceramicacaramelo.backend.strategy.CalcularPrecoVendaPecaStrategy(entityManager));

        List<IStrategy> rnsAlterarPeca = new ArrayList<>();
        rnsAlterarPeca.add(new br.com.ceramicacaramelo.backend.strategy.ValidarExistenciaPecaStrategy(entityManager));
        rnsAlterarPeca.add(new br.com.ceramicacaramelo.backend.strategy.ValidarDadosObrigatoriosPecaStrategy(entityManager));
        rnsAlterarPeca.add(new br.com.ceramicacaramelo.backend.strategy.CalcularPrecoVendaPecaStrategy(entityManager));

        List<IStrategy> rnsExcluirPeca = new ArrayList<>();
        rnsExcluirPeca.add(new br.com.ceramicacaramelo.backend.strategy.ValidarExistenciaPecaStrategy(entityManager));

        Map<String, List<IStrategy>> rnsPeca = new HashMap<>();
        rnsPeca.put("SALVAR", rnsSalvarPeca);
        rnsPeca.put("ALTERAR", rnsAlterarPeca);
        rnsPeca.put("EXCLUIR", rnsExcluirPeca);
        rnsPeca.put("CONSULTAR", new ArrayList<>());

        rns.put(br.com.ceramicacaramelo.backend.domain.Peca.class.getName(), rnsPeca);

        // Regras de Negócio para Pedidos e Estoque (RF0053, RN0028)
        List<IStrategy> rnsSalvarPedido = new ArrayList<>();
        rnsSalvarPedido.add(new br.com.ceramicacaramelo.backend.strategy.ValidarEstoquePedidoStrategy(entityManager));
        rnsSalvarPedido.add(new br.com.ceramicacaramelo.backend.strategy.ProcessarPagamentoPedidoStrategy(entityManager));
        rnsSalvarPedido.add(new br.com.ceramicacaramelo.backend.strategy.BaixarEstoquePedidoStrategy(entityManager));

        List<IStrategy> rnsAlterarPedido = new ArrayList<>();
        rnsAlterarPedido.add(new br.com.ceramicacaramelo.backend.strategy.ProcessarTrocaPedidoStrategy(entityManager));

        Map<String, List<IStrategy>> rnsPedido = new HashMap<>();
        rnsPedido.put("SALVAR", rnsSalvarPedido);
        rnsPedido.put("ALTERAR", rnsAlterarPedido);
        rnsPedido.put("EXCLUIR", new ArrayList<>());
        rnsPedido.put("CONSULTAR", new ArrayList<>());

        rns.put(br.com.ceramicacaramelo.backend.domain.Pedido.class.getName(), rnsPedido);

        // Cupons
        Map<String, List<IStrategy>> rnsCupom = new HashMap<>();
        rnsCupom.put("SALVAR", new ArrayList<>());
        rnsCupom.put("ALTERAR", new ArrayList<>());
        rnsCupom.put("EXCLUIR", new ArrayList<>());
        rnsCupom.put("CONSULTAR", new ArrayList<>());

        rns.put(br.com.ceramicacaramelo.backend.domain.Cupom.class.getName(), rnsCupom);

        // Logs de Transação
        Map<String, List<IStrategy>> rnsLog = new HashMap<>();
        rnsLog.put("SALVAR", new ArrayList<>());
        rnsLog.put("ALTERAR", new ArrayList<>());
        rnsLog.put("EXCLUIR", new ArrayList<>());
        rnsLog.put("CONSULTAR", new ArrayList<>());

        rns.put(br.com.ceramicacaramelo.backend.domain.LogTransacao.class.getName(), rnsLog);

        // Usuários
        Map<String, List<IStrategy>> rnsUsuario = new HashMap<>();
        rnsUsuario.put("SALVAR", new ArrayList<>());
        rnsUsuario.put("ALTERAR", new ArrayList<>());
        rnsUsuario.put("EXCLUIR", new ArrayList<>());
        rnsUsuario.put("CONSULTAR", new ArrayList<>());

        rns.put(br.com.ceramicacaramelo.backend.domain.Usuario.class.getName(), rnsUsuario);
    }

    @Override
    public String salvar(EntidadeDominio entidade) {
        return executarRegras(entidade, "SALVAR");
    }

    @Override
    public String alterar(EntidadeDominio entidade) {
        return executarRegras(entidade, "ALTERAR");
    }

    @Override
    public String deletar(EntidadeDominio entidade) {
        return executarRegras(entidade, "EXCLUIR");
    }

    @Override
    public List<EntidadeDominio> consultar(EntidadeDominio entidade) {
        String nomeClasse = entidade.getClass().getName();
        return daos.get(nomeClasse).consultar(entidade);
    }

    @Override
    public PageDTO<EntidadeDominio> consultarPaginado(EntidadeDominio entidade, int page, int size) {
        String nomeClasse = entidade.getClass().getName();
        return daos.get(nomeClasse).consultarPaginado(entidade, page, size);
    }

    private String executarRegras(EntidadeDominio entidade, String operacao) {
        String nomeClasse = entidade.getClass().getName();
        StringBuilder mensagensErro = new StringBuilder();

        Map<String, List<IStrategy>> regrasClasse = rns.get(nomeClasse);
        if (regrasClasse != null) {
            List<IStrategy> regras = regrasClasse.get(operacao);
            if (regras != null) {
                for (IStrategy regra : regras) {
                    String erro = regra.processar(entidade);
                    if (erro != null) {
                        mensagensErro.append(erro).append("\n");
                    }
                }
            }
        }

        if (mensagensErro.length() > 0) {
            return mensagensErro.toString();
        }

        IDAO dao = daos.get(nomeClasse);
        if (dao != null) {
            if (operacao.equals("SALVAR")) dao.salvar(entidade);
            else if (operacao.equals("ALTERAR")) dao.alterar(entidade);
            else if (operacao.equals("EXCLUIR")) dao.deletar(entidade);

            // RNF0012: Registro de log de auditoria para operações de escrita
            if (!(entidade instanceof br.com.ceramicacaramelo.backend.domain.LogTransacao)) {
                registrarLogTransacao(entidade, operacao);
            }
        }
        return null;
    }

    private void registrarLogTransacao(EntidadeDominio entidade, String operacao) {
        try {
            IDAO logDao = daos.get(br.com.ceramicacaramelo.backend.domain.LogTransacao.class.getName());
            if (logDao != null) {
                br.com.ceramicacaramelo.backend.domain.LogTransacao log = new br.com.ceramicacaramelo.backend.domain.LogTransacao();
                log.setDataHora(java.time.LocalDateTime.now());
                log.setOperacao(operacao);
                log.setEntidade(entidade.getClass().getSimpleName());

                String usuarioResponsavel = "CLIENTE / SISTEMA";
                StringBuilder detalhes = new StringBuilder();
                if (entidade instanceof br.com.ceramicacaramelo.backend.domain.Pedido p) {
                    if (p.getCliente() != null && p.getCliente().getNome() != null) {
                        usuarioResponsavel = p.getCliente().getNome();
                    }
                    detalhes.append("Pedido: ").append(p.getCodigoPedido())
                            .append(", Status: ").append(p.getStatus())
                            .append(", Total: R$ ").append(p.getValorTotal());
                } else if (entidade instanceof br.com.ceramicacaramelo.backend.domain.Cliente c) {
                    usuarioResponsavel = c.getNome() != null ? c.getNome() : "Novo Cliente";
                    detalhes.append("Cliente: ").append(c.getNome()).append(", CPF: ").append(c.getCpf());
                } else if (entidade instanceof br.com.ceramicacaramelo.backend.domain.Peca p) {
                    usuarioResponsavel = "ADMIN";
                    detalhes.append("Peça: ").append(p.getNome()).append(", SKU: ").append(p.getSku());
                } else {
                    detalhes.append("ID: ").append(entidade.getId());
                }

                log.setUsuario(usuarioResponsavel);
                log.setDetalhes(detalhes.toString());
                logDao.salvar(log);
            }
        } catch (Exception e) {
            System.err.println("Erro ao registrar log de transação: " + e.getMessage());
        }
    }
}
