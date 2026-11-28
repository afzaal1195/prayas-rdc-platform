import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { stopActing } from '../../api/adminApi';
import { logout } from '../../api/staffApi';
import type { Me } from '../../api/types';
import { DOMAIN_ROLE_LABELS, GLOBAL_ROLE_LABELS } from '../../lib/roleLabels';
import { useDocumentTitle } from '../../hooks/useDocumentTitle';
import { DevSwitcher } from './DevSwitcher';
import { StaffHeader } from './StaffHeader';
import '../../styles/form.css';
import '../../styles/dashboard.css';
import '../../styles/admin.css';

/** e.g. "Lead", or "Member · Coordinator, Hospitality & Logistics". */
export function describeRoles(me: Me): string {
  const parts: string[] = [GLOBAL_ROLE_LABELS[me.globalRole] ?? me.globalRole];
  for (const r of me.domainRoles) {
    parts.push(`${DOMAIN_ROLE_LABELS[r.role] ?? r.role}, ${r.domainName}`);
  }
  return parts.join(' · ');
}

interface Props {
  me: Me;
  active: 'requests' | 'my-tours' | 'my-tasks' | 'approvals' | 'teams' | 'itineraries' | 'tasks' | 'admin';
  title: string;
  children: ReactNode;
}

/** The frame shared by every signed-in staff page: header, who-am-I bar, navigation. */
export function StaffLayout({ me, active, title, children }: Props) {
  useDocumentTitle(title);
  const showDevSwitch = me.devTools && (me.canAdmin || me.actingAs !== null);

  const logOut = async () => {
    try {
      await logout();
    } finally {
      window.location.href = '/staff';
    }
  };

  const stopTesting = async () => {
    try {
      await stopActing();
    } finally {
      window.location.reload();
    }
  };

  return (
    <div className="page page-staff">
      <StaffHeader title={title}>
        <div className="header-user">
          <button type="button" className="header-logout" onClick={logOut}>
            Log out
          </button>
          <span className="who">
            Signed in as <strong>{me.name}</strong> ({describeRoles(me)})
          </span>
        </div>
      </StaffHeader>

      <div className="dashboard-toolbar">
        <nav className="staff-nav" aria-label="Staff sections">
          {me.canViewTours && (
            <Link to="/staff" className={active === 'requests' ? 'active' : ''}>
              Tour requests
            </Link>
          )}
          <Link to="/staff/my-tours" className={active === 'my-tours' ? 'active' : ''}>
            My tours
          </Link>
          <Link to="/staff/my-tasks" className={active === 'my-tasks' ? 'active' : ''}>
            My tasks
          </Link>
          {(me.globalRole !== 'MEMBER' || me.domainRoles.length > 0) && (
            <Link to="/staff/tasks" className={active === 'tasks' ? 'active' : ''}>
              Tasks
            </Link>
          )}
          {me.canWorkApprovals && (
            <Link to="/staff/approvals" className={active === 'approvals' ? 'active' : ''}>
              Approvals
            </Link>
          )}
          {me.canWorkTeams && (
            <Link to="/staff/teams" className={active === 'teams' ? 'active' : ''}>
              Teams
            </Link>
          )}
          {me.canPlanItineraries && (
            <Link to="/staff/itineraries" className={active === 'itineraries' ? 'active' : ''}>
              Itineraries
            </Link>
          )}
          {me.canAdmin && (
            <Link to="/staff/admin" className={active === 'admin' ? 'active' : ''}>
              Admin
            </Link>
          )}
        </nav>
        {showDevSwitch ? <DevSwitcher me={me} /> : <span />}
      </div>

      {me.actingAs && (
        <div className="acting-banner" role="status">
          <span>
            Testing as <strong>{me.name}</strong> — you&apos;re really signed in as{' '}
            <strong>{me.actingAs.realName}</strong>.
          </span>
          <button type="button" className="btn-reset" onClick={stopTesting}>
            Back to myself
          </button>
        </div>
      )}

      {children}
    </div>
  );
}

/** A friendly "you can't see this" panel, for staff whose role doesn't include a page. */
export function StaffNotice({ title, message }: { title: string; message: string }) {
  return (
    <div className="notice-card">
      <h2>{title}</h2>
      <p>{message}</p>
    </div>
  );
}