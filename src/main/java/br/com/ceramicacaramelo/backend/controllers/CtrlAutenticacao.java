package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.dao.UsuarioDAO;
import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.Usuario;
import br.com.ceramicacaramelo.backend.dto.LoginDTO;
import br.com.ceramicacaramelo.backend.dto.NovoAdminDTO;
import br.com.ceramicacaramelo.backend.dto.UsuarioDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/auth")
public class CtrlAutenticacao {

    @Autowired
    private UsuarioDAO usuarioDAO;

    @Autowired
    private EntityManager entityManager;

    @PostMapping("/login")
    @Transactional
    public ResponseEntity<?> login(@RequestBody LoginDTO dto) {
        if (dto.getLogin() == null || dto.getLogin().trim().isEmpty() ||
            dto.getSenha() == null || dto.getSenha().trim().isEmpty()) {
            return ResponseEntity.badRequest().body("Login e senha são obrigatórios.");
        }

        String loginTrim = dto.getLogin().trim();
        String senhaTrim = dto.getSenha().trim();

        // 1. Busca na tabela de usuários
        Usuario usuario = usuarioDAO.buscarPorLogin(loginTrim);

        // 2. Se não encontrou em usuários, verifica se existe cliente com esse e-mail e sincroniza
        if (usuario == null) {
            try {
                Cliente cliente = entityManager.createQuery(
                    "SELECT c FROM Cliente c WHERE LOWER(c.email) = LOWER(:email)", Cliente.class)
                    .setParameter("email", loginTrim)
                    .getSingleResult();

                if (cliente != null) {
                    usuario = new Usuario();
                    usuario.setNome(cliente.getNome());
                    usuario.setLogin(cliente.getEmail());
                    usuario.setSenha(cliente.getSenha());
                    usuario.setPerfil("CLIENTE");
                    usuario.setAtivo(cliente.getAtivo() != null ? cliente.getAtivo() : true);
                    usuario.setClienteId(cliente.getId());
                    usuario.setDataCadastro(cliente.getDataCadastro() != null ? cliente.getDataCadastro() : LocalDateTime.now());
                    usuarioDAO.salvar(usuario);
                }
            } catch (NoResultException ignored) {
            }
        }

        if (usuario == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Usuário ou senha incorretos.");
        }

        if (Boolean.FALSE.equals(usuario.getAtivo())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Esta conta de usuário está inativada.");
        }

        // Validação de senha (compatível com hash SHA-256 RNF0033 e contas seed de teste)
        String senhaHash = CtrlCliente.criptografarSenha(senhaTrim);
        if (!usuario.getSenha().equals(senhaTrim) && !usuario.getSenha().equals(senhaHash)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Usuário ou senha incorretos.");
        }

        UsuarioDTO usuarioDTO = toDTO(usuario);
        return ResponseEntity.ok(usuarioDTO);
    }

    @PostMapping("/admin")
    @Transactional
    public ResponseEntity<?> criarAdmin(@RequestBody NovoAdminDTO dto) {
        if (dto.getNome() == null || dto.getNome().trim().isEmpty()) {
            return ResponseEntity.badRequest().body("O nome do administrador é obrigatório.");
        }
        if (dto.getLogin() == null || dto.getLogin().trim().isEmpty()) {
            return ResponseEntity.badRequest().body("O login do administrador é obrigatório.");
        }
        if (dto.getSenha() == null || dto.getSenha().trim().isEmpty()) {
            return ResponseEntity.badRequest().body("A senha do administrador é obrigatória.");
        }

        String loginTrim = dto.getLogin().trim();
        Usuario existente = usuarioDAO.buscarPorLogin(loginTrim);
        if (existente != null) {
            return ResponseEntity.badRequest().body("Já existe um usuário com o login '" + loginTrim + "'.");
        }

        Usuario novoAdmin = new Usuario();
        novoAdmin.setNome(dto.getNome().trim());
        novoAdmin.setLogin(loginTrim);
        novoAdmin.setSenha(CtrlCliente.criptografarSenha(dto.getSenha().trim()));
        novoAdmin.setPerfil("ADMIN");
        novoAdmin.setAtivo(true);
        novoAdmin.setDataCadastro(LocalDateTime.now());

        usuarioDAO.salvar(novoAdmin);

        return ResponseEntity.status(HttpStatus.CREATED).body(toDTO(novoAdmin));
    }

    @GetMapping("/admin")
    public ResponseEntity<List<UsuarioDTO>> listarAdmins() {
        Usuario filtro = new Usuario();
        filtro.setPerfil("ADMIN");
        List<UsuarioDTO> lista = usuarioDAO.consultar(filtro).stream()
            .map(e -> toDTO((Usuario) e))
            .collect(Collectors.toList());

        return ResponseEntity.ok(lista);
    }

    private UsuarioDTO toDTO(Usuario u) {
        return new UsuarioDTO(
            u.getId(),
            u.getNome(),
            u.getLogin(),
            u.getPerfil(),
            u.getAtivo(),
            u.getClienteId(),
            u.getDataCadastro()
        );
    }
}
