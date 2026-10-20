package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.facade.IFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/clientes")
public class CtrlCliente {

    @Autowired
    private IFacade fachada;

    @Autowired
    private br.com.ceramicacaramelo.backend.dao.UsuarioDAO usuarioDAO;

    @PostMapping
    public ResponseEntity<String> salvar(@RequestBody Cliente cliente) {
        String senhaOriginal = cliente.getSenha();
        String erro = fachada.salvar(cliente);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        if (senhaOriginal != null && !senhaOriginal.trim().isEmpty() && !senhaOriginal.startsWith("{SHA256}")) {
            cliente.setSenha(criptografarSenha(senhaOriginal.trim()));
            fachada.alterar(cliente);
        }
        sincronizarUsuario(cliente);
        return ResponseEntity.ok("Cliente cadastrado com sucesso");
    }

    @PutMapping
    public ResponseEntity<String> alterar(@RequestBody Cliente cliente) {
        if (cliente.getSenha() != null && !cliente.getSenha().trim().isEmpty() && !cliente.getSenha().startsWith("{SHA256}")) {
            String erro = fachada.alterar(cliente);
            if (erro != null) {
                return ResponseEntity.badRequest().body(erro);
            }
            cliente.setSenha(criptografarSenha(cliente.getSenha().trim()));
            fachada.alterar(cliente);
            sincronizarUsuario(cliente);
            return ResponseEntity.ok("Cliente atualizado com sucesso");
        }
        String erro = fachada.alterar(cliente);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        sincronizarUsuario(cliente);
        return ResponseEntity.ok("Cliente atualizado com sucesso");
    }

    public static String criptografarSenha(String senhaPura) {
        if (senhaPura == null || senhaPura.startsWith("{SHA256}")) {
            return senhaPura;
        }
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(senhaPura.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder("{SHA256}");
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return senhaPura;
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> excluir(@PathVariable Long id) {
        Cliente cliente = new Cliente();
        cliente.setId(id);
        String erro = fachada.deletar(cliente);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        br.com.ceramicacaramelo.backend.domain.Usuario usuario = usuarioDAO.buscarPorClienteId(id);
        if (usuario != null) {
            usuarioDAO.deletar(usuario);
        }
        return ResponseEntity.ok("Cliente excluído com sucesso");
    }

    private void sincronizarUsuario(Cliente cliente) {
        if (cliente == null || cliente.getEmail() == null) return;
        try {
            br.com.ceramicacaramelo.backend.domain.Usuario usuario = null;
            if (cliente.getId() != null) {
                usuario = usuarioDAO.buscarPorClienteId(cliente.getId());
            }
            if (usuario == null) {
                usuario = usuarioDAO.buscarPorLogin(cliente.getEmail());
            }

            if (usuario == null) {
                usuario = new br.com.ceramicacaramelo.backend.domain.Usuario();
                usuario.setNome(cliente.getNome());
                usuario.setLogin(cliente.getEmail());
                usuario.setSenha(cliente.getSenha() != null ? cliente.getSenha() : "123456");
                usuario.setPerfil("CLIENTE");
                usuario.setAtivo(cliente.getAtivo() != null ? cliente.getAtivo() : true);
                usuario.setClienteId(cliente.getId());
                usuario.setDataCadastro(java.time.LocalDateTime.now());
                usuarioDAO.salvar(usuario);
            } else {
                usuario.setNome(cliente.getNome());
                usuario.setLogin(cliente.getEmail());
                if (cliente.getSenha() != null && !cliente.getSenha().trim().isEmpty()) {
                    usuario.setSenha(cliente.getSenha());
                }
                if (cliente.getAtivo() != null) {
                    usuario.setAtivo(cliente.getAtivo());
                }
                if (cliente.getId() != null) {
                    usuario.setClienteId(cliente.getId());
                }
                usuarioDAO.alterar(usuario);
            }
        } catch (Exception e) {
            System.err.println("Erro ao sincronizar usuario do cliente: " + e.getMessage());
        }
    }

    @GetMapping
    public ResponseEntity<?> consultar(@RequestParam(required = false) String termo,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        Cliente clienteFiltro = new Cliente();
        if (termo != null && !termo.trim().isEmpty()) {
            clienteFiltro.setNome(termo);
        }
        return ResponseEntity.ok(fachada.consultarPaginado(clienteFiltro, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> buscarPorId(@PathVariable Long id) {
        Cliente cliente = new Cliente();
        cliente.setId(id);
        java.util.List<?> resultados = fachada.consultar(cliente);
        if (resultados != null && !resultados.isEmpty()) {
            return ResponseEntity.ok(resultados.get(0));
        }
        return ResponseEntity.notFound().build();
    }
}
