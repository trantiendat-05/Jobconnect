import { useState } from 'react';
import { Link } from 'react-router-dom';
import PublicSiteLayout from '../public/PublicSiteLayout';
import AuthMascot from './AuthMascot';
import { useRegistration } from './registration';
import { RegistrationFeedback, RegistrationField, RegistrationGuard, RegistrationSubmit } from './RegistrationUI';
import './registration.css';

export default function CandidateRegistration({session}){
  const registration=useRegistration(session,'candidate');
  const [form,setForm]=useState({fullName:'',email:'',password:'',confirmPassword:''});
  const field=name=>({value:form[name],onChange:event=>setForm(current=>({...current,[name]:event.target.value}))});
  return <PublicSiteLayout session={session} className="jr-shell jr-candidate"><RegistrationGuard session={session}><main className="jc-container jr-auth-layout"><AuthMascot/><section className="jr-card jr-candidate-card" aria-labelledby="candidate-registration-title"><Link to="/" className="jc-brand jr-auth-brand" aria-label="JobConnect — Về trang chủ"><span className="jc-brand-mark" aria-hidden="true">J<span/></span><span>Job<span>Connect</span></span></Link><h1 id="candidate-registration-title">Đăng ký ứng viên</h1><p className="jr-card-description">Tài khoản dành cho người tìm việc trên JobConnect.</p><form onSubmit={event=>{event.preventDefault();registration.submit(form)}} aria-busy={registration.busy}><RegistrationFeedback registration={registration}/><fieldset disabled={registration.busy||registration.stage!=='new'}><legend className="jr-sr-only">Thông tin tài khoản ứng viên</legend><RegistrationField label="Họ và tên" required maxLength={150} autoComplete="name" placeholder="Nhập họ và tên của bạn" {...field('fullName')}/><RegistrationField label="Email" type="email" required maxLength={320} autoComplete="email" placeholder="email@example.com" {...field('email')}/><RegistrationField label="Mật khẩu" type="password" required autoComplete="new-password" {...field('password')}/><RegistrationField label="Xác nhận mật khẩu" type="password" required autoComplete="new-password" {...field('confirmPassword')}/></fieldset><RegistrationSubmit registration={registration}>Tạo tài khoản ứng viên</RegistrationSubmit></form></section></main></RegistrationGuard></PublicSiteLayout>;
}
