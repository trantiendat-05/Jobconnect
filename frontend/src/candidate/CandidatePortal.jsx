import { Link, Navigate, Route, Routes } from 'react-router-dom';
import { useData } from '../home/HomePage';
import Icon from '../home/Icon';
import DashboardLayout from '../dashboard/DashboardLayout';
import { DashboardLoading, DashboardPageHeader, DashboardStat } from '../dashboard/DashboardUI';
import { CandidateApplications, CandidateApplicationDetail, CandidateEmpty, CandidateError, CandidateLoading, rows } from './CandidateViews';
import './candidate.css';

const navigation=[['','Tổng quan','chart','Tổng quan'],['profile','Hồ sơ cá nhân','user','Hồ sơ của bạn'],['skills','Kỹ năng','code','Hồ sơ của bạn'],['resumes','CV của tôi','file','Hồ sơ của bạn'],['saved','Việc làm đã lưu','heart','Việc làm'],['applications','Đơn ứng tuyển','briefcase','Việc làm'],['notifications','Thông báo','bell','Tài khoản'],['settings','Cài đặt tài khoản','settings','Tài khoản']];

export default function CandidatePortal({session,renderPage}){
  if(session.loading)return <DashboardLoading/>;
  if(!session.user)return <Navigate to="/login" replace/>;
  if(session.user.role!=='CANDIDATE')return <Navigate to={session.user.role==='EMPLOYER'?'/employer':'/admin'} replace/>;
  return <Workspace key={session.user.id} session={session} renderPage={renderPage}/>;
}
function Workspace({session,renderPage}){
  const profile=useData('/candidates/me/profile');
  return <DashboardLayout session={session} navigation={navigation} name={profile.data?.fullName}><Routes><Route index element={<CandidateDashboard profile={profile} user={session.user}/>}/>{navigation.slice(1).map(([path,label])=><Route key={path} path={path} element={renderPage(path,label,profile.retry)}/>)}<Route path="applications/:id" element={<CandidateApplicationDetail/>}/><Route path="*" element={<CandidateEmpty title="Không tìm thấy trang" text="Chọn một mục trong menu ứng viên để tiếp tục."/>}/></Routes></DashboardLayout>;
}
export function CandidatePageHeader({page,title}){
  const descriptions={profile:'Giới thiệu năng lực và định hướng nghề nghiệp của bạn.',skills:'Cập nhật những kỹ năng giúp bạn sẵn sàng cho công việc mới.',resumes:'Chuẩn bị hồ sơ phù hợp cho mỗi cơ hội bạn lựa chọn.',saved:'Những công việc bạn quan tâm, được lưu gọn ở một nơi.',applications:'Theo dõi hồ sơ đã gửi và trạng thái tuyển dụng.',notifications:'Các cập nhật và thông tin dành riêng cho bạn.',settings:'Quản lý thông tin đăng nhập và bảo mật tài khoản.'};
  return <DashboardPageHeader title={title} description={descriptions[page]}/>;
}

function CandidateDashboard({profile,user}){
  const applications=useData('/candidates/me/applications?page=0&size=4');
  const resumes=useData('/candidates/me/resumes?page=0&size=1');
  const saved=useData('/candidates/me/saved-jobs?page=0&size=1');
  const notifications=useData('/notifications');
  const skills=useData('/candidates/me/skills');
  const stats=[['Đơn ứng tuyển','briefcase','applications',applications.data?.totalElements,applications],['Việc làm đã lưu','heart','saved',saved.data?.totalElements,saved],['CV của tôi','file','resumes',resumes.data?.totalElements,resumes],['Thông báo chưa đọc','megaphone','notifications',notifications.data?rows(notifications.data).filter(item=>!item.readAt).length:null,notifications]];
  return <>
    <DashboardPageHeader title="Tổng quan" description="Quản lý hồ sơ và theo dõi các cơ hội nghề nghiệp của bạn."><Link className="jc-button jc-button-primary" to="/jobs"><Icon name="search" size={17}/>Tìm việc làm</Link></DashboardPageHeader>
    <section className="cp-stats ds-stats" aria-label="Tổng quan tài khoản">{stats.map(([label,icon,path,count,source])=><DashboardStat key={path} className={'cp-stat-'+path} label={label} icon={icon} path={'/candidate/'+path} count={count} loading={source.loading} error={source.error} onRetry={source.retry}/>)}</section>
    <div className="cp-dashboard-grid"><section className="cp-panel cp-recent-applications"><div className="cp-panel-heading"><div><h2>Ứng tuyển gần đây</h2><p>Theo dõi các cơ hội bạn đã lựa chọn.</p></div><Link to="/candidate/applications">Xem tất cả<Icon name="arrow" size={15}/></Link></div>{applications.loading?<CandidateLoading/>:applications.error?<CandidateError message={applications.error} retry={applications.retry}/>:<CandidateApplications data={applications.data} compact/>}</section>
      <aside className="cp-dashboard-aside"><section className="cp-panel cp-profile-checklist"><div className="cp-panel-heading"><h2>Hồ sơ của bạn</h2><Icon name="user" size={20}/></div>{profile.error?<CandidateError message={profile.error} retry={profile.retry}/>:<><p className="cp-muted">Một hồ sơ rõ ràng giúp bạn giới thiệu tốt hơn về mình.</p><ul>{[['Thông tin cá nhân',profile.data?.fullName,'profile'],['Giới thiệu chuyên môn',profile.data?.headline,'profile'],['Kỹ năng',rows(skills.data).length,'skills'],['CV ứng tuyển',resumes.data?.totalElements,'resumes']].map(([label,value,path])=><li key={label}><Link to={'/candidate/'+path}><span className={value?'is-complete':''}><Icon name={value?'check':'pen'} size={13}/></span>{label}<Icon name="chevron" size={14}/></Link></li>)}</ul><Link className="jc-button jc-button-outline" to="/candidate/profile">Cập nhật hồ sơ<Icon name="arrow" size={16}/></Link></>}</section>
      <section className="cp-privacy-card"><Icon name="file" size={24}/><h2>CV của bạn được giữ riêng tư</h2><p>CV chỉ được cung cấp cho nhà tuyển dụng của công việc bạn ứng tuyển.</p><Link to="/candidate/resumes">Quản lý CV<Icon name="arrow" size={16}/></Link></section></aside>
    </div>
    <section className="cp-panel cp-recent-notifications"><div className="cp-panel-heading"><div><h2>Thông báo mới nhất</h2><p>Cập nhật dành riêng cho tài khoản của bạn.</p></div><Link to="/candidate/notifications">Xem tất cả<Icon name="arrow" size={15}/></Link></div>{notifications.loading?<CandidateLoading/>:notifications.error?<CandidateError message={notifications.error} retry={notifications.retry}/>:rows(notifications.data).length?<div className="cp-notification-preview">{rows(notifications.data).slice(0,3).map(item=><Link to="/candidate/notifications" key={item.id}><span className={'cp-notice-symbol'+(!item.readAt?' is-unread':'')}><Icon name="megaphone" size={19}/></span><div><h3>{item.title}</h3><p>{item.body}</p></div><time dateTime={item.createdAt}>{new Date(item.createdAt).toLocaleDateString('vi-VN')}</time><Icon name="chevron" size={15}/></Link>)}</div>:<CandidateEmpty title="Bạn chưa có thông báo" text="Các cập nhật mới sẽ xuất hiện tại đây."/>}</section>
    <p className="cp-account-caption">Đăng nhập bằng {user.email} · Tài khoản Ứng viên</p>
  </>;
}
