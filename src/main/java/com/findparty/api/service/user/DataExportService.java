package com.findparty.api.service.user;

import java.time.Clock;

import com.findparty.api.dto.response.user.UserDataExport;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.export.DataExportRepository;
import com.findparty.api.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Exportação dos dados pessoais do próprio usuário (portabilidade, LGPD art. 18). */
@Service
public class DataExportService {

    private final DataExportRepository export;
    private final CurrentUserService currentUser;
    private final UserMapper mapper;
    private final Clock clock;

    public DataExportService(DataExportRepository export, CurrentUserService currentUser, UserMapper mapper,
                             Clock clock) {
        this.export = export;
        this.currentUser = currentUser;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserDataExport export(AuthenticatedUser principal) {
        User me = currentUser.require(principal);
        Long id = me.getId();
        return new UserDataExport(clock.instant(), mapper.toProfile(me), me.getTermsAcceptedAt(), me.getTermsVersion(),
                export.following(id), export.followers(id), export.blockedUsers(id), export.followedVenues(id),
                export.likedParties(id), export.favoriteParties(id), export.attendances(id), export.ratings(id),
                export.posts(id), export.comments(id), export.reports(id));
    }
}
