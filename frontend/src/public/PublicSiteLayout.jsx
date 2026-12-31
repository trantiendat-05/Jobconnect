import { useRef } from 'react';
import { HomeFooter, HomeHeader, HomeHelp } from '../home/HomePage';
import './public.css';

export default function PublicSiteLayout({session,children,legacy=false,className=''}){
  const help=useRef(null);
  const employerLink=session.user?.role==='EMPLOYER'?'/employer/jobs':'/register/employer';
  const header=<HomeHeader session={session} employerLink={employerLink}/>;
  const footer=<><HomeFooter session={session} employerLink={employerLink} openHelp={()=>help.current?.showModal()}/><HomeHelp dialogRef={help}/></>;
  return <div id="jc-top" className={legacy?'jc-public-legacy':`jc-home jc-public-page ${className}`}>
    {legacy?<div className="jc-home jc-public-chrome">{header}</div>:header}
    {children}
    {legacy?<div className="jc-home jc-public-chrome">{footer}</div>:footer}
  </div>;
}
