package com.findparty.api.model.user;

/**
 * Quem pode ver as festas em que o usuário marcou "vou" ou "fui" na lista de participantes.
 * EVERYONE = qualquer usuário logado; FOLLOWERS = só quem o segue (padrão); NOBODY = ninguém.
 * O organizador da festa e os administradores sempre veem a lista completa.
 */
public enum AttendanceVisibility {
    EVERYONE, FOLLOWERS, NOBODY
}
