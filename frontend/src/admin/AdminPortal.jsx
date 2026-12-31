import { Navigate, Route, Routes } from 'react-router-dom';
import DashboardLayout from '../dashboard/DashboardLayout';
import { DashboardLoading } from '../dashboard/DashboardUI';
import { CandidateEmpty } from '../candidate/CandidateViews';
import AdminDashboard from './AdminDashboard';
import { AdminApplications, AdminCatalog, AdminCompanies, AdminJobs, AdminNotifications, AdminUserDetail, AdminUsers } from './AdminViews';
import '../candidate/candidate.css';
import './admin.css';

const navigation=[['','Tổng quan','chart','Tổng quan'],['users','Người dùng','users','Quản lý'],['companies','Công ty','building','Quản lý'],['jobs','Tin tuyển dụng','briefcase','Quản lý'],['applications','Đơn ứng tuyển','file','Quản lý'],['categories','Danh mục ngành nghề','book','Danh mục'],['skills','Kỹ năng','code','Danh mục'],['notifications','Thông báo','bell','Hệ thống']];
export default function AdminPortal({session}){
  if(session.loading)return <DashboardLoading/>;
  if(!session.user)return <Navigate to="/login" replace/>;
  if(session.user.role!=='ADMIN')return <Navigate to={session.user.role==='EMPLOYER'?'/employer':'/candidate'} replace/>;
  return <DashboardLayout session={session} navigation={navigation} className="ad-shell" contentClassName="ad-main"><Routes><Route index element={<AdminDashboard/>}/><Route path="users" element={<AdminUsers session={session}/>}/><Route path="users/:id" element={<AdminUserDetail session={session}/>}/><Route path="companies" element={<AdminCompanies/>}/><Route path="jobs" element={<AdminJobs/>}/><Route path="applications" element={<AdminApplications/>}/><Route path="categories" element={<AdminCatalog key="categories" kind="categories"/>}/><Route path="skills" element={<AdminCatalog key="skills" kind="skills"/>}/><Route path="notifications" element={<AdminNotifications/>}/><Route path="*" element={<CandidateEmpty title="Không tìm thấy trang" text="Chọn một mục trong menu quản trị để tiếp tục."/>}/></Routes></DashboardLayout>;
}